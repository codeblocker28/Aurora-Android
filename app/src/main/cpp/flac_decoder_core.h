#pragma once

#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

#include <FLAC/stream_decoder.h>

namespace aurora {

struct FlacFormat {
    unsigned sampleRate = 0;
    unsigned channels = 0;
    unsigned bitsPerSample = 0;
};

/** Owns a detached file descriptor and decodes one bounded PCM chunk at a time. */
class FlacDecoderCore {
public:
    static std::unique_ptr<FlacDecoderCore> openFd(int fd, std::string* error);
    ~FlacDecoderCore();

    FlacDecoderCore(const FlacDecoderCore&) = delete;
    FlacDecoderCore& operator=(const FlacDecoderCore&) = delete;

    /** Returns false for a decoder/I/O error; a successful empty result is end-of-stream. */
    bool read(size_t maxBytes, std::vector<uint8_t>* pcm);
    bool seekToSample(uint64_t sample);
    bool isSeekable() const;
    const FlacFormat& format() const { return format_; }
    const std::string& error() const { return error_; }

private:
    explicit FlacDecoderCore(int fd) : fd_(fd) {}
    void fail(const char* message);
    void fail(const std::string& message);

    static FLAC__StreamDecoderReadStatus readCallback(const FLAC__StreamDecoder*, FLAC__byte[], size_t*, void*);
    static FLAC__StreamDecoderSeekStatus seekCallback(const FLAC__StreamDecoder*, FLAC__uint64, void*);
    static FLAC__StreamDecoderTellStatus tellCallback(const FLAC__StreamDecoder*, FLAC__uint64*, void*);
    static FLAC__StreamDecoderLengthStatus lengthCallback(const FLAC__StreamDecoder*, FLAC__uint64*, void*);
    static FLAC__bool eofCallback(const FLAC__StreamDecoder*, void*);
    static FLAC__StreamDecoderWriteStatus writeCallback(const FLAC__StreamDecoder*, const FLAC__Frame*, const FLAC__int32* const[], void*);
    static void metadataCallback(const FLAC__StreamDecoder*, const FLAC__StreamMetadata*, void*);
    static void errorCallback(const FLAC__StreamDecoder*, FLAC__StreamDecoderErrorStatus, void*);

    FLAC__StreamDecoder* decoder_ = nullptr;
    int fd_ = -1;
    std::vector<uint8_t> pending_;
    size_t offset_ = 0;
    FlacFormat format_;
    bool failed_ = false;
    bool seekable_ = false;
    std::string error_;
};

} // namespace aurora
