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

import json
import re
from unittest.mock import patch

from django.test import RequestFactory, SimpleTestCase

from deploy_board.webapp import capacity_views


@patch.object(capacity_views, "IS_PINTEREST", True)
class CapacityViewTest(SimpleTestCase):
    def setUp(self):
        self.env = {
            "envName": "example",
            "stageName": "prod",
            "state": "NORMAL",
            "description": "Capacity < blue & green >",
        }
        self.factory = RequestFactory()
        self.start_patch("environs_helper.get_env_by_stage", self.env)
        self.start_patch("environs_helper.get_all_env_stages", [self.env])
        self.start_patch("environs_helper.get_env_capacity", [])
        self.start_patch("get_env_groups", [])
        self.start_patch("baseimages_helper.get_all_providers", [])
        self.start_patch("clusters_helper.get_cluster", None)

    def start_patch(self, name, value):
        patcher = patch(f"{capacity_views.__name__}.{name}", return_value=value)
        patcher.start()
        self.addCleanup(patcher.stop)

    def get_capacity(self, params, **headers):
        request = self.factory.get(
            "/env/example/prod/config/capacity/", params, **headers
        )
        return capacity_views.EnvCapacityConfigView.as_view()(
            request, "example", "prod"
        )

    def test_capacity_data_is_rendered_as_inert_json(self):
        response = self.get_capacity({"adv": "true", "create_new": "false"})
        script = re.search(
            r'<script id="capacity-info" type="application/json">(.*?)</script>',
            response.content.decode(),
        )
        self.assertIsNotNone(script)
        encoded = script.group(1)
        self.assertNotRegex(encoded, r"[<>&]")
        data = json.loads(encoded)
        self.assertEqual(data["env"]["description"], self.env["description"])
        self.assertIs(data["adv"], True)
        self.assertIs(data["create_new"], False)

    def test_ajax_returns_only_boolean_flags(self):
        for value, expected in (
            ("TRUE", True),
            ("1", True),
            ("false", False),
            ("example", False),
            ("", False),
        ):
            with self.subTest(value=value):
                response = self.get_capacity(
                    {"adv": value, "create_new": value},
                    HTTP_X_REQUESTED_WITH="XMLHttpRequest",
                )
                data = json.loads(response.content)
                self.assertIs(data["adv"], expected)
                self.assertIs(data["create_new"], expected)
