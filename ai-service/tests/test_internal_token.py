"""проверяет защиту внутренних запросов к AI-сервису."""

import os
import unittest
from unittest.mock import patch

from fastapi import HTTPException
from app.main import verify_internal_token


class InternalTokenTest(unittest.TestCase):
    def test_rejects_missing_and_wrong_secret_when_configured(self):
        with patch.dict(os.environ, {"DOCFLOW_AI_INTERNAL_TOKEN": "known-test-secret"}):
            for provided in (None, "wrong"):
                with (
                    self.subTest(provided=provided),
                    self.assertRaises(HTTPException) as error,
                ):
                    verify_internal_token(provided)
                self.assertEqual(403, error.exception.status_code)

    def test_accepts_matching_secret(self):
        with patch.dict(os.environ, {"DOCFLOW_AI_INTERNAL_TOKEN": "known-test-secret"}):
            verify_internal_token("known-test-secret")

    def test_local_development_without_secret_remains_available(self):
        with patch.dict(os.environ, {"DOCFLOW_AI_INTERNAL_TOKEN": ""}):
            verify_internal_token(None)
