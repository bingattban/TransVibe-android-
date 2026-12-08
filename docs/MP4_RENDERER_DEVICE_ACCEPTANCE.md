# MP4 renderer candidate and resource measurement

This change introduces an isolated Media3 Transformer candidate, using the existing pinned Media3 version. It is exposed only through the experimental Preview controls; production Release remains unapproved. A successful build is not evidence of actual video rendering on an ARM64 phone.

## Device acceptance (pending)
- Render a short local clip with audio, Arabic and English cues, gaps and overlapping cue boundaries. Confirm output plays externally, retains audio, shows correctly shaped Arabic, and never displays cues outside intended intervals.
- Check landscape, portrait, long/wrapped text, video rotation, low storage and unsupported codecs. Confirm output cannot overwrite the source.
- Cancel mid-render and verify partial cache cleanup. Test repeated export and no simultaneous render for one renderer instance.
- Run fixed 1-, 10- and 60-minute clips on the same device with the same codec, size, cue list and temperature conditions. Record actual wall time, RTF, output bytes, Java heap before/after; separately sample peak PSS and battery/thermal behavior. No improvement percentage until baseline and candidate measurements exist.
- Add job-scoped invocation, progress/cancel UX and SAF publication only after validation; test provider failure and keep the source unchanged. Keep SRT/VTT and live playback unchanged.
- Run airplane-mode translation with predownloaded packs; separately accept each ASR model per owner policy.

Do not mark this feature accepted based on JVM tests or signed APKs alone.

## Track verification and process memory observations
- Before rendering, MediaExtractor must find a source video track with a sample. After rendering, it must find an output video track with a sample, and an audio sample when the source has an audio sample. Rejected output is discarded before handoff. This does not prove complete decoding, duration, synchronization, language selection or visual quality.
- PSS before/after the render is sampled in KiB when available; it is process-wide and not a measured peak. The existing Java heap and elapsed/output metrics are unchanged in purpose. Device acceptance must still record sampled peak PSS and thermal/battery behavior.

## Preview timing and resource diagnostics
The saved Results/Studio experimental MP4 panel shows RTF, before/after process PSS, signed source-to-output duration deltas (output minus source), and output audio-minus-video duration gap. Positive durations are taken only from tracks with a detected sample; the maximum per media type is used, not a matched language/track identity. Missing metadata is unavailable, never zero. These measurements do not establish subtitle synchronization or peak memory. Record these alongside actual playback, including start/middle/end cue checks, Arabic shaping and audio quality; no production acceptance without device evidence.

## Arabic and mixed-direction bitmap layout
The experimental renderer uses Android StaticLayout with first-strong paragraph direction, logical text order, centered wrapping and a bounded bitmap sized from the actual video effect frame. Text is reduced only to a defined minimum; if the complete cue cannot fit, rendering fails rather than cutting words. No change to saved text, SRT/VTT, cue timing, or Release availability. Verify Arabic joining, diacritics, English/numbers in Arabic sentences, multiline captions, portrait/landscape, rotation, gaps and excessively long cues on a real device. The bounded texture is not proof of actual readability or a memory benchmark.
