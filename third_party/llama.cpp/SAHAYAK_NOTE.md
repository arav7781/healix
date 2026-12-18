# llama.cpp copy used by Sahayak

This is a trimmed copy of llama.cpp (MIT licence, see LICENSE), upstream commit
ggml-org/llama.cpp@f5e6915c2, taken from the llama-cpp-python 0.3.38 source
package on PyPI. Only what the engine needs is kept: CMakeLists.txt, cmake/,
ggml/, src/, include/, vendor/, LICENSE and licenses/. Nothing was changed.

To update it, replace these folders with the same ones from a newer llama.cpp,
then run engine/build_engine.sh and the engine checks again.
