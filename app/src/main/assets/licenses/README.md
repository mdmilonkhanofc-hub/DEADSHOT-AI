# Third-party audio runtime notices

The audio engine source adapters and model-pack installers are migrated from the connected legacy DEADSHOT AI source tree. These notices are retained with the Android app sources:

- Sherpa-ONNX Android runtime: Apache License 2.0. The runtime dependency is declared separately in Gradle; the license text is included here for redistribution notice compliance.
- Whisper-related upstream components: MIT notice retained from the source integration. The model files are downloaded from their pinned upstream revision and are separately checked by SHA-256. The presence of this notice does not relicense any model weights or other third-party material.

No model weights are bundled in this target branch. Audio model packs must be explicitly installed by the owner into app-private storage, checked against pinned size/hash values, and reported as unavailable until validation succeeds.

For each future model, voice, font or media asset, record the exact source, immutable revision, hash, licence, usage restrictions and rollback/removal procedure before activation.
