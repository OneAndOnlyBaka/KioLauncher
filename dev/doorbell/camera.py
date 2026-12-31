# SPDX-License-Identifier: GPL-3.0-or-later
"""A doorbell with a way back for sound: one behind RTSP as Reolink's, one that speaks WebRTC itself as Matter's do."""
from homeassistant.components.camera import Camera, CameraEntityCapabilities, CameraEntityFeature, WebRTCAnswer, WebRTCError
from homeassistant.helpers.aiohttp_client import async_get_clientsession

class Bell(Camera):
    _attr_supported_features = CameraEntityFeature.STREAM
    _attr_camera_entity_capabilities = CameraEntityCapabilities(two_way_audio=True)
    def __init__(self, name):
        super().__init__(); self._attr_name = name; self._attr_unique_id = name
    async def stream_source(self): return "rtsp://127.0.0.1:8656/bell?video&audio&backchannel=1"
    async def async_camera_image(self, width=None, height=None): return None

class Direct(Bell):
    async def async_handle_async_webrtc_offer(self, offer_sdp, session_id, send_message):
        async with async_get_clientsession(self.hass).post("http://127.0.0.1:1994/api/webrtc?src=bell", data=offer_sdp, headers={"Content-Type": "application/sdp"}) as r:
            text = await r.text()
            send_message(WebRTCAnswer(text) if r.status in (200, 201) else WebRTCError("bell", text))
    async def async_on_webrtc_candidate(self, session_id, candidate): return None

async def async_setup_platform(hass, config, add, info=None):
    add([Bell("Test bell"), Direct("Test bell direct")])
