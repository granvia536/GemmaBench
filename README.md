# GemmaBench

An independent Android benchmark app for measuring Gemma 3 1B IT `.litertlm` inference on CPU and GPU.

## Target phone
- Redmi Note 12 Pro+
- MediaTek Dimensity 1080
- 8 GB RAM
- Mali-G68 MC4 GPU
- Model: `gemma3-1b-it-int4.litertlm`

## What it measures
The app runs three passes per selected backend and reports the average decode throughput where all passes succeed. It uses LiteRT-LM's native benchmark telemetry, not text length or streamed-chunk estimates:
- Engine + conversation initialization time
- Time to first token
- Prefill token count and tokens/second
- Decode token count and tokens/second
- Available RAM after each run
- Battery temperature

CPU and GPU use identical 128-token prefill and 128-token decode benchmark settings. A GPU initialization or execution failure is shown as unavailable; the app never silently substitutes CPU results for GPU results.

## Install / build
Open this repository in Android Studio, or use **Actions → Build GemmaBench APK** to build a debug APK. The workflow uploads the APK as a `GemmaBench-debug` artifact.

The model is selected from device storage and copied into the app's private files directory. It is never bundled into the APK. Select the exact `gemma3-1b-it-int4.litertlm` file from your phone.

## Diagnostic files
The app can import a text diagnostic file and export benchmark results as a text report. Imported diagnostics are read locally and are not uploaded.

## Requirements
Android 8.0 (API 26) or newer. LiteRT-LM Kotlin API 0.20.0.

## Official API
[Google AI Edge LiteRT-LM Android guide](https://developers.google.com/edge/litert-lm/android)
