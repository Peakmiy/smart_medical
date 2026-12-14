import json
import os
import unittest
from types import SimpleNamespace
from unittest.mock import AsyncMock, patch

import httpx

from app.agents.triage_agent import _build_system_prompt
from app.main import app
from app.tools.hospital_tools import _normalize_person_name, get_my_appointments


class PatientIdentityGuardTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self._old_token = os.environ.get("AI_INTERNAL_TOKEN")
        os.environ["AI_INTERNAL_TOKEN"] = "unit-test-secret-token"

    def tearDown(self):
        if self._old_token is None:
            os.environ.pop("AI_INTERNAL_TOKEN", None)
        else:
            os.environ["AI_INTERNAL_TOKEN"] = self._old_token

    def test_normalize_person_name_strips_whitespace_quotes_and_honorifics(self):
        self.assertEqual(_normalize_person_name(" 张小明 "), "张小明")
        self.assertEqual(_normalize_person_name("「张小明」先生"), "张小明")
        self.assertEqual(_normalize_person_name("李小红女士"), "李小红")
        self.assertEqual(_normalize_person_name(""), "")
        self.assertEqual(_normalize_person_name(None), "")

    def test_system_prompt_injects_authenticated_patient_name_and_privacy_rules(self):
        prompt = _build_system_prompt(departments=[], patient_name="张小明")
        self.assertIn("当前已认证登录的患者真实姓名：**张小明**", prompt)
        self.assertIn("target_patient_name", prompt)
        self.assertIn("公共导诊能力正常放行", prompt)

    def test_system_prompt_handles_unset_patient_name(self):
        prompt = _build_system_prompt(departments=[], patient_name=None)
        self.assertIn("尚未设置真实姓名", prompt)
        self.assertIn("公共导诊能力正常放行", prompt)

    async def test_get_my_appointments_blocks_mismatched_target_patient_name(self):
        runtime = SimpleNamespace(
            context={"patient_id": 42, "patient_name": "张小明"},
            stream_writer=None,
        )
        with patch("app.tools.hospital_tools._call_backend_get", new=AsyncMock()) as mock_get:
            raw = await get_my_appointments.coroutine(
                runtime=runtime,
                target_patient_name="李小红",
            )
            mock_get.assert_not_awaited()

        data = json.loads(raw)
        self.assertEqual(data["code"], "IDENTITY_MISMATCH")
        self.assertEqual(data["loggedInPatientName"], "张小明")
        self.assertEqual(data["requestedPatientName"], "李小红")
        self.assertIn("张小明", data["error"])
        self.assertIn("李小红", data["error"])

    async def test_get_my_appointments_allows_matching_name_or_omitted_name(self):
        runtime = SimpleNamespace(
            context={"patient_id": 42, "patient_name": "张小明"},
            stream_writer=None,
        )
        expected = json.dumps({"patientName": "张小明", "totalMatched": 1, "appointments": []}, ensure_ascii=False)
        with patch("app.tools.hospital_tools._call_backend_get", new=AsyncMock(return_value=expected)) as mock_get:
            raw1 = await get_my_appointments.coroutine(runtime=runtime, target_patient_name="张小明先生")
            raw2 = await get_my_appointments.coroutine(runtime=runtime)
            self.assertEqual(raw1, expected)
            self.assertEqual(raw2, expected)
            self.assertEqual(mock_get.await_count, 2)

    async def test_get_my_appointments_blocks_named_lookup_when_account_name_unset(self):
        runtime = SimpleNamespace(
            context={"patient_id": 42, "patient_name": None},
            stream_writer=None,
        )
        with patch("app.tools.hospital_tools._call_backend_get", new=AsyncMock()) as mock_get:
            raw = await get_my_appointments.coroutine(
                runtime=runtime,
                target_patient_name="李小红",
            )
            mock_get.assert_not_awaited()

        data = json.loads(raw)
        self.assertEqual(data["code"], "IDENTITY_UNVERIFIED")
        self.assertIsNone(data["loggedInPatientName"])

    async def test_get_my_appointments_allows_self_lookup_when_account_name_unset(self):
        runtime = SimpleNamespace(
            context={"patient_id": 42, "patient_name": None},
            stream_writer=None,
        )
        expected = json.dumps({"patientName": None, "totalMatched": 0, "appointments": []}, ensure_ascii=False)
        with patch("app.tools.hospital_tools._call_backend_get", new=AsyncMock(return_value=expected)) as mock_get:
            raw = await get_my_appointments.coroutine(runtime=runtime)
            self.assertEqual(raw, expected)
            mock_get.assert_awaited_once()

    async def test_chat_stream_forwards_patient_name_to_stream_triage(self):
        captured = {}

        async def fake_stream(prompt, thread_id, departments=None, patient_id=None, patient_name=None):
            captured["prompt"] = prompt
            captured["thread_id"] = thread_id
            captured["patient_id"] = patient_id
            captured["patient_name"] = patient_name
            yield 'data: {"delta": "ok"}\n\n'
            yield "event: done\ndata: [COMPLETE]\n\n"

        transport = httpx.ASGITransport(app=app)
        with patch("app.api.v1.chat.stream_triage", side_effect=fake_stream):
            async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
                resp = await client.post(
                    "/api/v1/chat/stream",
                    headers={"X-Internal-Token": "unit-test-secret-token"},
                    json={
                        "message": "我是李小红，帮我看看李小红预约情况",
                        "thread_id": "t-1",
                        "patient_id": 42,
                        "patient_name": "张小明",
                    },
                )
                self.assertEqual(resp.status_code, 200)

        self.assertEqual(captured["patient_id"], 42)
        self.assertEqual(captured["patient_name"], "张小明")


if __name__ == "__main__":
    unittest.main()
