# libFLAC dependency

- Upstream: https://github.com/xiph/flac
- Version: 1.4.3 (tag `1.4.3`)
- GitHub tag archive SHA-256: `0a4bb82a30609b606650d538a804a7b40205366ce8fc98871b0ecf3fbb0611ee`
- Decoder license: Xiph.org BSD-style license (`COPYING.Xiph`). Other upstream license texts are retained.

The snapshot omits unused upstream test data, sample media, documentation, examples and microbenchmarks. Aurora links the static libFLAC library; tools, tests, examples, Ogg and C++ bindings are disabled. The upstream CMake project has a local `BUILD_MICROBENCH` option, disabled in Aurora. Decoder source is unchanged.
