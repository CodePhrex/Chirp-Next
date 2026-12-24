# ORB-10B — active HDR and bloom integration

Aqua renders into a linear RGBA16F scene with depth, then extracts bright regions
at quarter resolution, applies horizontal and vertical blur, and composites with
exposure, tone mapping and sRGB conversion. On unsupported/incomplete HDR targets,
the entire pass chain retries in RGBA8. HDR is internal rendering, not HDR-display
output. The fallback cannot retain overbright values and is not visually equivalent.

The extraction and blur programs must be linked separately; querying blur uniforms
from the extraction shader previously prevented renderer initialization. The liquid
fragment shader now passes through overbright values instead of applying an early
tone map. Targets are rebuilt on surface resize or context recreation; failed
allocation reports a renderer error rather than drawing to an incomplete target.

The Lab reports the selected format. Android runtime QA must observe an
`ORB_FRAME_OK` log from a completed error-free GL pass chain, in addition to its
existing launch, process, UI, crash and screenshot checks. The latest reported
viewport must be square within two pixels and at least 160 × 160 physical pixels
on the hosted emulator. The Lab uses a bounded square GPU surface and scrolling
controls, with the approved foreground color supplied by a themed Surface. This is a smoke gate,
not physical-device or visual acceptance. Both precision tiers, all state colors,
real-device throughput, lifecycle changes and reference fidelity still require
targeted acceptance testing. The approved sphere geometry, interactions, and
collection standards are unchanged. No scheduled development automation is enabled.
