# Copyright 2026 Pinterest, Inc.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

import base64
import json

from django.test import SimpleTestCase

from deploy_board.webapp.capacity_views import _build_emergency_prefill_token


class BuildEmergencyPrefillTokenTest(SimpleTestCase):
    """Tests for the Emergency Entitlement CTA prefill-token builder.

    The token's contract is pinned by pinconsole's ``buildPrefillToken`` in
    ``EntitlementsRequestForm.tsx``: a base64url-encoded compact JSON payload
    with no padding. Drifting from that format silently breaks the deep-link
    (the drawer opens with nothing prefilled), so these tests exist mostly to
    catch accidental format changes.
    """

    @staticmethod
    def _decode(token):
        # base64url-decode, accounting for the padding we strip on encode.
        padding = "=" * (-len(token) % 4)
        return json.loads(base64.urlsafe_b64decode(token + padding).decode("utf-8"))

    def test_payload_contents(self):
        token = _build_emergency_prefill_token("webapp", "prod")

        self.assertEqual(
            self._decode(token),
            {"emergencyRequest": True, "service": "webapp-prod"},
        )

    def test_uses_base64url_charset_without_padding(self):
        # The standard-base64 chars `+` and `/` would url-encode and change the
        # token's shape on the wire; `=` is the padding pinconsole's encoder
        # strips. None of them should appear.
        token = _build_emergency_prefill_token(
            "granulate", "webapp-indexer-entitlement"
        )

        self.assertNotIn("+", token)
        self.assertNotIn("/", token)
        self.assertNotIn("=", token)

    def test_json_payload_is_compact(self):
        # Pinconsole's `encodePrefill` uses `JSON.stringify` with no spaces.
        # Our `json.dumps` call must stay aligned (`separators=(",", ":")`) or
        # the tokens won't round-trip byte-for-byte with hand-generated ones.
        token = _build_emergency_prefill_token("svc", "canary")

        raw = base64.urlsafe_b64decode(token + "=" * (-len(token) % 4)).decode("utf-8")

        self.assertNotIn(" ", raw)
        self.assertNotIn("\n", raw)

    def test_preserves_hyphens_and_underscores_in_names(self):
        # Service names like `granulate-webapp-indexer-entitlement` must survive
        # intact — pinconsole matches on exact service string to find the
        # existing entitlement.
        token = _build_emergency_prefill_token(
            "granulate-webapp-indexer", "entitlement_prod"
        )

        self.assertEqual(
            self._decode(token)["service"],
            "granulate-webapp-indexer-entitlement_prod",
        )
