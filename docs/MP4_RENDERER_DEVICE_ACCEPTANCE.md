# MP4 renderer candidate and resource measurement

This change introduces an isolated Media3 Transformer candidate, using the existing pinned Media3 version. It is deliberately not wired to the public export buttons. A successful build is not evidence of actual video rendering on an ARM64 phone.

## Device acceptance (pending)
- Render a short local clip with audio, Arabic and English cues, gaps and overlapping cue boundaries. Confirm output plays externally, retains audio, shows correctly shaped Arabic, and never displays cues outside intended intervals.
- Check landscape, portrait, long/wrapped text, video rotation, low storage and unsupported codecs. Confirm output cannot overwrite the source.
- Cancel mid-render and verify partial cache cleanup. Test repeated export and no simultaneous render for one renderer instance.
- Run fixed 1-, 10- and 60-minute clips on the same device with the same codec, size, cue list and temperature conditions. Record actual wall time, RTF, output bytes, Java heap before/after; separately sample peak PSS and battery/thermal behavior. No improvement percentage until baseline and candidate measurements exist.
- Add job-scoped invocation, progress/cancel UX and SAF publication only after validation; test provider failure and keep the source unchanged. Keep SRT/VTT and live playback unchanged.
- Run airplane-mode translation with predownloaded packs; separately accept each ASR model per owner policy.

Do not mark this feature accepted based on JVM tests or signed APKs alone.
