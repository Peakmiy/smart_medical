import os
import unittest
from unittest.mock import AsyncMock, patch

import httpx

from app.main import app


class InternalAuthTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self._old_token = os.environ.get("AI_INTERNAL_TOKEN")
        os.environ["AI_INTERNAL_TOKEN"] = "unit-test-secret-token"

    def tearDown(self):
        if self._old_token is None:
            os.environ.pop("AI_INTERNAL_TOKEN", None)
        else:
            os.environ["AI_INTERNAL_TOKEN"] = self._old_token

    async def test_health_endpoint_is_public(self):
        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
            resp = await client.get("/health")
            self.assertEqual(resp.status_code, 200)
            self.assertEqual(resp.json(), {"status": "ok"})

    async def test_chat_endpoints_reject_missing_or_invalid_token(self):
        transport = httpx.ASGITransport(app=app)
        async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
            r1 = await client.post("/api/v1/chat/stream", json={"message": "头晕", "thread_id": "t1"})
            self.assertEqual(r1.status_code, 403)

            r2 = await client.get(
                "/api/v1/chat/messages",
                params={"thread_id": "t1"},
                headers={"X-Internal-Token": "wrong-token"},
            )
            self.assertEqual(r2.status_code, 403)

            r3 = await client.delete("/api/v1/chat/messages", params={"thread_id": "t1"})
            self.assertEqual(r3.status_code, 403)

    async def test_chat_endpoints_allow_valid_token(self):
        transport = httpx.ASGITransport(app=app)
        with patch("app.api.v1.chat.get_history", new=AsyncMock(return_value=[])) as mock_get, \
             patch("app.api.v1.chat.clear_history", new=AsyncMock(return_value=None)) as mock_clear:
            headers = {"X-Internal-Token": "unit-test-secret-token"}
            async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
                r1 = await client.get("/api/v1/chat/messages", params={"thread_id": "t1"}, headers=headers)
                self.assertEqual(r1.status_code, 200)
                self.assertEqual(r1.json(), {"messages": []})
                mock_get.assert_awaited_once_with("t1")

                r2 = await client.delete("/api/v1/chat/messages", params={"thread_id": "t1"}, headers=headers)
                self.assertEqual(r2.status_code, 200)
                self.assertEqual(r2.json(), {"success": True})
                mock_clear.assert_awaited_once_with("t1")


if __name__ == "__main__":
    unittest.main()
