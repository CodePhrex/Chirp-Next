# CH-025 — Preview session isolation

CI #89 passed assembly, unit tests and lint for CH-024. Its artifact 15313719656 is available. Visual and physical acceptance remain outstanding.

Each local preview receives a generation token; release, pause, cancellation and destruction invalidate queued frames and errors. A busy worker requires a fresh hold. No network transmission is implied.

Manual regression: hold/release rapidly, pause during capture, deny permission, resume and hold again. Verify no stale audio or error changes a newer session, and no capture remains after release. CI and device tests pending. Original artwork and nine-state/haptic acceptance remain open. Next: accessible state controls and transition tests.
