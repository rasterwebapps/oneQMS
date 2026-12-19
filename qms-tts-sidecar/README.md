# qms-tts-sidecar (Optional Offline Neural TTS Container for Closed-LAN DM-B)

## Responsibilities (`FR-DSP-006`, `DEC-10`, `GAP-03`)
- Runs 100% offline inside closed-LAN `DM-B` deployments (zero internet, zero cloud API cost).
- Synthesizes 2-clause natural prosody audio (`"Token number G-042,"` + `"please proceed to Room 204."`) using:
  - **`piper-runner/`:** Piper ONNX models (English & extensible international languages).
  - **`indic-tts-runner/`:** AI4Bharat Indic-TTS / VITS models (`ta`, `hi`, `ml`, `te`, `kn`).
  - **`normalizer/`:** `-16 LUFS` loudness normalization + silence trimming + lazy model load/unload (RAM budget: ~1.5–2 GB; `DM-B` server budget: +2 vCPU / +4 GB RAM).
