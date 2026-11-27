#include "flac_decoder_core.h"

#include <algorithm>
#include <cerrno>
#include <cstring>
#include <limits>
#include <sys/stat.h>
#include <unistd.h>

namespace aurora {
namespace {
constexpr char kInvalidStream[] = "Invalid or unsupported FLAC stream";
bool isNotSeekable() { return errno == ESPIPE; }
}

std::unique_ptr<FlacDecoderCore> FlacDecoderCore::openFd(int fd, std::string* error) {
    if (fd < 0) { if (error) *error = "Invalid source file descriptor"; return nullptr; }
    auto state = std::unique_ptr<FlacDecoderCore>(new FlacDecoderCore(fd));
    state->seekable_ = lseek(fd, 0, SEEK_CUR) >= 0;
    if (!state->seekable_ && !isNotSeekable()) state->fail("Unable to inspect source descriptor");
    state->decoder_ = FLAC__stream_decoder_new();
    if (!state->decoder_) state->fail("Unable to allocate libFLAC decoder");
    if (!state->failed_ && FLAC__stream_decoder_init_stream(state->decoder_, readCallback, seekCallback, tellCallback, lengthCallback, eofCallback, writeCallback, metadataCallback, errorCallback, state.get()) != FLAC__STREAM_DECODER_INIT_STATUS_OK) state->fail("libFLAC stream initialization failed");
    if (!state->failed_ && (!FLAC__stream_decoder_process_until_end_of_metadata(state->decoder_) || state->failed_ || state->format_.sampleRate == 0 || state->format_.channels == 0)) state->fail(kInvalidStream);
    if (state->failed_) { if (error) *error = state->error_; return nullptr; }
    return state;
}

FlacDecoderCore::~FlacDecoderCore() {
    if (decoder_) { FLAC__stream_decoder_finish(decoder_); FLAC__stream_decoder_delete(decoder_); }
    if (fd_ >= 0) close(fd_);
}

void FlacDecoderCore::fail(const char* message) { fail(std::string(message)); }
void FlacDecoderCore::fail(const std::string& message) { failed_ = true; if (error_.empty()) error_ = message; }

bool FlacDecoderCore::read(size_t maxBytes, std::vector<uint8_t>* pcm) {
    pcm->clear();
    if (maxBytes == 0) return true;
    if (failed_) return false;
    while (offset_ >= pending_.size()) {
        pending_.clear(); offset_ = 0;
        if (FLAC__stream_decoder_get_state(decoder_) == FLAC__STREAM_DECODER_END_OF_STREAM) return true;
        if (!FLAC__stream_decoder_process_single(decoder_)) { fail("libFLAC frame processing failed"); return false; }
        if (failed_) return false;
    }
    const size_t count = std::min(maxBytes, pending_.size() - offset_);
    pcm->insert(pcm->end(), pending_.begin() + static_cast<std::ptrdiff_t>(offset_), pending_.begin() + static_cast<std::ptrdiff_t>(offset_ + count));
    offset_ += count;
    return true;
}

bool FlacDecoderCore::seekToSample(uint64_t sample) {
    if (failed_) return false;
    if (!seekable_) { fail("Source descriptor does not support seeking"); return false; }
    pending_.clear(); offset_ = 0;
    if (!FLAC__stream_decoder_seek_absolute(decoder_, static_cast<FLAC__uint64>(sample))) { fail("libFLAC seek failed"); return false; }
    return true;
}

bool FlacDecoderCore::isSeekable() const { return seekable_; }

FLAC__StreamDecoderReadStatus FlacDecoderCore::readCallback(const FLAC__StreamDecoder*, FLAC__byte buffer[], size_t* bytes, void* clientData) {
    auto* state = static_cast<FlacDecoderCore*>(clientData);
    if (*bytes == 0) return FLAC__STREAM_DECODER_READ_STATUS_CONTINUE;
    ssize_t count; do { count = ::read(state->fd_, buffer, *bytes); } while (count < 0 && errno == EINTR);
    if (count > 0) { *bytes = static_cast<size_t>(count); return FLAC__STREAM_DECODER_READ_STATUS_CONTINUE; }
    if (count == 0) { *bytes = 0; return FLAC__STREAM_DECODER_READ_STATUS_END_OF_STREAM; }
    state->fail(std::string("Source read failed: ") + std::strerror(errno));
    return FLAC__STREAM_DECODER_READ_STATUS_ABORT;
}

FLAC__StreamDecoderSeekStatus FlacDecoderCore::seekCallback(const FLAC__StreamDecoder*, FLAC__uint64 offset, void* clientData) {
    auto* state = static_cast<FlacDecoderCore*>(clientData);
    if (offset > static_cast<FLAC__uint64>(std::numeric_limits<off_t>::max())) { state->fail("Requested source offset is out of range"); return FLAC__STREAM_DECODER_SEEK_STATUS_ERROR; }
    if (lseek(state->fd_, static_cast<off_t>(offset), SEEK_SET) >= 0) return FLAC__STREAM_DECODER_SEEK_STATUS_OK;
    if (isNotSeekable()) return FLAC__STREAM_DECODER_SEEK_STATUS_UNSUPPORTED;
    state->fail(std::string("Source seek failed: ") + std::strerror(errno));
    return FLAC__STREAM_DECODER_SEEK_STATUS_ERROR;
}

FLAC__StreamDecoderTellStatus FlacDecoderCore::tellCallback(const FLAC__StreamDecoder*, FLAC__uint64* offset, void* clientData) {
    auto* state = static_cast<FlacDecoderCore*>(clientData); const off_t current = lseek(state->fd_, 0, SEEK_CUR);
    if (current >= 0) { *offset = static_cast<FLAC__uint64>(current); return FLAC__STREAM_DECODER_TELL_STATUS_OK; }
    if (isNotSeekable()) return FLAC__STREAM_DECODER_TELL_STATUS_UNSUPPORTED;
    state->fail(std::string("Source position query failed: ") + std::strerror(errno));
    return FLAC__STREAM_DECODER_TELL_STATUS_ERROR;
}

FLAC__StreamDecoderLengthStatus FlacDecoderCore::lengthCallback(const FLAC__StreamDecoder*, FLAC__uint64* length, void* clientData) {
    auto* state = static_cast<FlacDecoderCore*>(clientData); struct stat info {};
    if (fstat(state->fd_, &info) == 0 && S_ISREG(info.st_mode) && info.st_size >= 0) { *length = static_cast<FLAC__uint64>(info.st_size); return FLAC__STREAM_DECODER_LENGTH_STATUS_OK; }
    if (errno == ESPIPE || !S_ISREG(info.st_mode)) return FLAC__STREAM_DECODER_LENGTH_STATUS_UNSUPPORTED;
    state->fail(std::string("Source length query failed: ") + std::strerror(errno));
    return FLAC__STREAM_DECODER_LENGTH_STATUS_ERROR;
}

FLAC__bool FlacDecoderCore::eofCallback(const FLAC__StreamDecoder*, void* clientData) {
    auto* state = static_cast<FlacDecoderCore*>(clientData); struct stat info {}; const off_t current = lseek(state->fd_, 0, SEEK_CUR);
    return fstat(state->fd_, &info) == 0 && S_ISREG(info.st_mode) && current >= 0 && current >= info.st_size;
}

FLAC__StreamDecoderWriteStatus FlacDecoderCore::writeCallback(const FLAC__StreamDecoder*, const FLAC__Frame* frame, const FLAC__int32* const buffer[], void* clientData) {
    auto* state = static_cast<FlacDecoderCore*>(clientData); const unsigned bytesPerSample = (state->format_.bitsPerSample + 7) / 8;
    if (bytesPerSample == 0 || bytesPerSample > sizeof(FLAC__int32) || frame->header.channels != state->format_.channels) { state->fail("FLAC frame format does not match STREAMINFO"); return FLAC__STREAM_DECODER_WRITE_STATUS_ABORT; }
    state->pending_.clear(); state->offset_ = 0;
    state->pending_.reserve(static_cast<size_t>(frame->header.blocksize) * state->format_.channels * bytesPerSample);
    for (unsigned sample = 0; sample < frame->header.blocksize; ++sample) for (unsigned channel = 0; channel < state->format_.channels; ++channel) {
        const uint32_t value = static_cast<uint32_t>(buffer[channel][sample]); // preserves signed low N two's-complement bits.
        for (unsigned byte = 0; byte < bytesPerSample; ++byte) state->pending_.push_back(static_cast<uint8_t>(value >> (8 * byte)));
    }
    return FLAC__STREAM_DECODER_WRITE_STATUS_CONTINUE;
}

void FlacDecoderCore::metadataCallback(const FLAC__StreamDecoder*, const FLAC__StreamMetadata* metadata, void* clientData) {
    if (metadata->type != FLAC__METADATA_TYPE_STREAMINFO) return;
    auto* state = static_cast<FlacDecoderCore*>(clientData);
    state->format_ = {metadata->data.stream_info.sample_rate, metadata->data.stream_info.channels, metadata->data.stream_info.bits_per_sample};
    if (state->format_.sampleRate == 0 || state->format_.channels == 0 || state->format_.channels > 8 || state->format_.bitsPerSample < 4 || state->format_.bitsPerSample > 32) state->fail(kInvalidStream);
}

void FlacDecoderCore::errorCallback(const FLAC__StreamDecoder*, FLAC__StreamDecoderErrorStatus status, void* clientData) { static_cast<FlacDecoderCore*>(clientData)->fail("libFLAC decoder error status=" + std::to_string(static_cast<int>(status))); }

} // namespace aurora
