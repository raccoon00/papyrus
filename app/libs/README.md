# MuPDF AAR

`fitz-1.28.5.aar` is built from MuPDF 1.28.5 (AGPL-3.0) for Android
`arm64-v8a` and `x86_64`.

Build recipe used:

1. Clone `ArtifexSoftware/mupdf-android-fitz` (1.28.5).
2. Extract the official `mupdf-1.28.5-source.tar.gz` into `libmupdf`.
3. `make -C libmupdf generate`
4. `./gradlew assembleRelease -PABI_FILTERS=arm64-v8a,x86_64`
5. Copy the resulting AAR here.

SHA-256:

```
9514eb4e9e03ad11926840f7cf65f4e07a794719af4e2a89f1d8c5af69035e46  fitz-1.28.5.aar
```

MuPDF is licensed under AGPL-3.0. See the repository `LICENSE`.
