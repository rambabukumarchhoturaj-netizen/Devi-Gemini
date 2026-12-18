# Devi AI Reference App

A separate UI prototype based on the supplied Devi app reference.

- Product name: Devi AI
- White raised 3D cards
- Bold black text
- Blue pastel background
- Sidebar and bottom navigation
- Separate settings pages

This is only the first UI prototype.
It does not yet connect to the AI model, Android permissions,
phone controls, or external APIs.


## Review notes (2026-11-24)
- Added mobile viewport and Android safe-area sizing so the layout follows the available phone screen.
- Recording flow: tap microphone to record, stop to preview, cancel to discard, and Send to add the recorded clip to the chat preview. After sending/cancelling, the composer returns to its idle Live button state.
- Recording is browser-local in this prototype. The audio clip is not uploaded, transcribed, or sent to an AI backend because no audio endpoint/backend is included in this ZIP.
- The Live button is explicitly prevented from pretending to start a real Live session; it explains that the Live AI audio engine is not connected.
- This ZIP contains no video-generation/video-upload control or video loading spinner implementation, so that particular video-button issue cannot be repaired from this source alone.
