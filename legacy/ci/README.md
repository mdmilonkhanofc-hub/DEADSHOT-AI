# Archived CI helpers

`reconstruct_project.py` is preserved from the Motion Studio development branch for provenance. It expects one of several external ZIP source archives and a separate `universal_project.py` overlay tool. Those ZIP archives are not tracked in the current source tree, and the active Android CI builds directly from the canonical Gradle project. This helper is therefore not placed under `tools/ci` and is not invoked by the build. Re-enable it only after its external archive inputs, provenance, hashes and overlay compatibility have been independently reviewed.
