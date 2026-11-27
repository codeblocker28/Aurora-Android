#include "flac_decoder_core.h"

#include <fcntl.h>
#include <unistd.h>

#include <filesystem>
#include <fstream>
#include <iostream>
#include <string>
#include <vector>

namespace fs = std::filesystem;

struct Spec { const char* name; unsigned rate; unsigned channels; unsigned bits; size_t frames; };
constexpr Spec kSpecs[] = {
    {"s16_44100_mono", 44100, 1, 16, 521}, {"s16_48000_stereo", 48000, 2, 16, 521},
    {"s24_48000_mono", 48000, 1, 24, 521}, {"s24_96000_stereo", 96000, 2, 24, 521},
    {"s24_192000_stereo", 192000, 2, 24, 521},
};

std::vector<uint8_t> bytes(const fs::path& path) {
    std::ifstream input(path, std::ios::binary);
    return {std::istreambuf_iterator<char>(input), std::istreambuf_iterator<char>()};
}

std::unique_ptr<aurora::FlacDecoderCore> openDecoder(const fs::path& path) {
    const int fd = open(path.c_str(), O_RDONLY);
    if (fd < 0) throw std::runtime_error("Could not open " + path.string());
    std::string error;
    auto decoder = aurora::FlacDecoderCore::openFd(fd, &error);
    if (!decoder) throw std::runtime_error(path.string() + ": " + error);
    return decoder;
}

std::vector<uint8_t> readAll(aurora::FlacDecoderCore& decoder, size_t startChunk = 1) {
    std::vector<uint8_t> all, part;
    for (size_t chunk = startChunk;; chunk = chunk == 307 ? 1 : chunk + 17) {
        if (!decoder.read(chunk, &part)) throw std::runtime_error("Decode failed: " + decoder.error());
        if (part.empty()) return all;
        all.insert(all.end(), part.begin(), part.end());
    }
}

void verifyFailure(const fs::path& path) {
    const int fd = open(path.c_str(), O_RDONLY);
    if (fd < 0) throw std::runtime_error("Could not open corrupt vector");
    std::string error;
    auto decoder = aurora::FlacDecoderCore::openFd(fd, &error);
    if (!decoder) return;
    std::vector<uint8_t> part;
    while (decoder->read(31, &part)) if (part.empty()) throw std::runtime_error("Corrupt vector reached EOS without a decoder error: " + path.string());
}

int main(int argc, char** argv) {
    if (argc != 2) return 2;
    const fs::path directory(argv[1]);
    try {
        for (const auto& spec : kSpecs) {
            const fs::path flac = directory / (std::string(spec.name) + ".flac");
            const auto expected = bytes(directory / (std::string(spec.name) + ".pcm"));
            auto decoder = openDecoder(flac);
            const auto format = decoder->format();
            if (format.sampleRate != spec.rate || format.channels != spec.channels || format.bitsPerSample != spec.bits || !decoder->isSeekable()) throw std::runtime_error("Unexpected format/capability: " + flac.string());
            if (readAll(*decoder) != expected) throw std::runtime_error("PCM mismatch: " + flac.string());
            const size_t frameBytes = spec.channels * ((spec.bits + 7) / 8);
            for (size_t sample : {size_t{0}, size_t{1}, spec.frames / 2, spec.frames - 1}) {
                if (!decoder->seekToSample(sample)) throw std::runtime_error("Seek failed: " + decoder->error());
                const std::vector<uint8_t> expectedTail(expected.begin() + static_cast<std::ptrdiff_t>(sample * frameBytes), expected.end());
                if (readAll(*decoder, 7) != expectedTail) throw std::runtime_error("Seek PCM mismatch: " + flac.string());
            }
            verifyFailure(directory / (std::string(spec.name) + ".truncated.flac"));
            verifyFailure(directory / (std::string(spec.name) + ".corrupt.flac"));
            std::cout << "PASS " << spec.name << '\n';
        }
    } catch (const std::exception& error) {
        std::cerr << "FAIL " << error.what() << '\n';
        return 1;
    }
    return 0;
}
