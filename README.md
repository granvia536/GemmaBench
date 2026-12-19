# GemmaBench

An independent Android benchmark app for measuring Gemma 3 1B IT `.litertlm` inference on CPU and GPU.

## Device target
- Redmi Note 12 Pro+ (Dimensity 1080)
- 8 GB RAM
- Model: `gemma3-1b-it-int4.litertlm`

## Build
Open this repository in Android Studio, or use the GitHub Actions workflow to build a debug APK. The model is selected from device storage and is never bundled into the APK.

## Benchmark notes
CPU and GPU runs use the same prompt and generation limit. Results include model load time, first-token latency, decode tokens/second, elapsed time, memory snapshots and battery temperature. GPU results are reported as unavailable if the LiteRT-LM GPU backend cannot initialize; the app never silently labels CPU fallback as GPU.

## Requirements
Android 8.0 (API 26) or newer. LiteRT-LM Kotlin API. See [Google AI Edge LiteRT-LM Android guide](https://developers.google.com/edge/litert-lm/android).
