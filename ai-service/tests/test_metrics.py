"""проверяет, что метрики AI-сервиса не раскрывают содержимое документа."""

import unittest

from fastapi.testclient import TestClient

from app.main import app


class AiMetricsTest(unittest.TestCase):
    def test_classification_request_updates_bounded_metrics_without_document_text(self):
        marker = "PRIVATE_CONTRACT_TEXT_SHOULD_NOT_APPEAR_IN_METRICS"
        with TestClient(app) as client:
            response = client.post("/classify-text", json={"text": marker})
            metrics = client.get("/metrics/")

        self.assertEqual(200, response.status_code)
        self.assertEqual(200, metrics.status_code)
        self.assertIn(
            'docflow_ai_requests_total{endpoint="/classify-text",status="200"}',
            metrics.text,
        )
        self.assertIn(
            'docflow_ai_request_seconds_count{endpoint="/classify-text"}', metrics.text
        )
        self.assertNotIn(marker, metrics.text)


if __name__ == "__main__":
    unittest.main()
