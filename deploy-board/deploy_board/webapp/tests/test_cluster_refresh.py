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

from html.parser import HTMLParser
from unittest.mock import DEFAULT, patch

from django.conf.urls import url
from django.contrib import messages
from django.contrib.messages.storage.fallback import FallbackStorage
from django.test import RequestFactory, SimpleTestCase, override_settings

from deploy_board.webapp import cluster_view


# The test environment pins Django 1.11; the live URLconf uses Django 4.2's re_path.
urlpatterns = [
    url(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/auto_refresh$",
        cluster_view.gen_auto_cluster_refresh_view,
        name="cluster_auto_refresh",
    ),
]


class NotificationInputParser(HTMLParser):
    def __init__(self):
        super().__init__()
        self.inputs = {}

    def handle_starttag(self, tag, attrs):
        attributes = dict(attrs)
        if tag == "input" and attributes.get("id") in ("emails", "slack_channels"):
            self.inputs[attributes["id"]] = attributes


@override_settings(ROOT_URLCONF=__name__)
class AutoRefreshNotificationsTest(SimpleTestCase):
    def setUp(self):
        patcher = patch.multiple(
            cluster_view,
            clusters_helper=DEFAULT,
            autoscaling_groups_helper=DEFAULT,
            common=DEFAULT,
        )
        self.mocks = patcher.start()
        self.addCleanup(patcher.stop)
        self.clusters = self.mocks["clusters_helper"]
        self.groups = self.mocks["autoscaling_groups_helper"]
        self.mocks["common"].get_cluster_name.return_value = "example-prod"
        self.clusters.get_cluster.return_value = {"autoRefresh": False}
        self.groups.get_group_info.return_value = {
            "groupInfo": {"emailRecipients": "old@example.com", "chatroom": "old"}
        }
        self.form = {
            "emails": "sre@example.com",
            "slack_channels": "oncall",
            "bakeTime": "2",
            "availabilitySettingRadio": "launchBeforeTerminate",
            "maxHealthyPercentage": "110",
            "checkpointPercentages": "50,100",
            "checkpointDelay": "3600",
            "instanceWarmup": "300",
            "enableAutoRefresh": "on",
        }

    def submit(self):
        self.request = RequestFactory().post(
            "/env/example/prod/cluster_replacements/auto_refresh/config/submit",
            self.form,
        )
        self.request.session = {}
        self.request._messages = FallbackStorage(self.request)
        return cluster_view.submit_auto_refresh_config(self.request, "example", "prod")

    def test_valid_lists_are_normalized_and_saved(self):
        self.form["emails"] = " sre@example.com, oncall+prod@example.com "
        self.form["slack_channels"] = " #sre-oncall, ops_team "

        response = self.submit()

        self.assertEqual(response.status_code, 302)
        self.assertEqual(
            response.url, "/env/example/prod/cluster_replacements/auto_refresh"
        )
        self.clusters.submit_cluster_auto_refresh_config.assert_called_once()
        self.clusters.update_cluster.assert_called_once_with(
            self.request, "example-prod", {"autoRefresh": True}
        )
        self.groups.update_group_info.assert_called_once_with(
            self.request,
            "example-prod",
            {
                "emailRecipients": "sre@example.com,oncall+prod@example.com",
                "chatroom": "#sre-oncall,ops_team",
            },
        )
        self.assertEqual(
            list(messages.get_messages(self.request))[0].level, messages.SUCCESS
        )

    def test_blank_recipients_are_allowed(self):
        for recipients in ("", " \t "):
            with self.subTest(recipients=recipients):
                for field in ("emails", "slack_channels"):
                    self.form[field] = recipients
                self.groups.reset_mock()

                response = self.submit()

                self.assertEqual(response.status_code, 302)
                saved = self.groups.update_group_info.call_args[0][2]
                self.assertEqual(saved["emailRecipients"], "")
                self.assertEqual(saved["chatroom"], "")

    def test_recipients_at_length_limit_are_allowed(self):
        email = "a" * 64 + "@" + "b" * 63 + "." + "c" * 63 + ".example"
        self.assertEqual(len(email), 200)
        self.form["emails"] = email
        self.form["slack_channels"] = "a" * 200

        self.submit()

        saved = self.groups.update_group_info.call_args[0][2]
        self.assertEqual(saved["emailRecipients"], email)
        self.assertEqual(saved["chatroom"], "a" * 200)

    def test_invalid_recipients_reject_entire_update(self):
        invalid_values = [
            ("emails", None),
            ("slack_channels", None),
            ("emails", "invalid"),
            ("emails", "sre@example.com,invalid"),
            ("emails", "x autofocus data-marker=changed"),
            ("emails", "a" * 201),
            ("slack_channels", "oncall other"),
            ("slack_channels", "oncall,ops data-marker=changed"),
            ("slack_channels", 'oncall"'),
            ("slack_channels", "oncall\nops"),
            ("slack_channels", "a" * 201),
        ]
        original_form = self.form.copy()
        for field, value in invalid_values:
            with self.subTest(field=field, value=value):
                self.form = dict(original_form, **{field: value})
                if value is None:
                    self.form.pop(field)

                response = self.submit()

                self.assertEqual(response.status_code, 302)
                self.assertEqual(
                    response.url,
                    "/env/example/prod/cluster_replacements/auto_refresh",
                )
                self.clusters.submit_cluster_auto_refresh_config.assert_not_called()
                self.clusters.update_cluster.assert_not_called()
                self.groups.update_group_info.assert_not_called()
                feedback = list(messages.get_messages(self.request))
                self.assertEqual(len(feedback), 1)
                self.assertEqual(feedback[0].level, messages.ERROR)

    def test_get_config_redirects_to_same_environment_and_stage(self):
        request = RequestFactory().get(
            "/env/example-api/prod_east/cluster_replacements/auto_refresh/config/get"
        )

        response = cluster_view.get_auto_refresh_config(
            request, "example-api", "prod_east"
        )

        self.assertEqual(response.status_code, 302)
        self.assertEqual(
            response.url,
            "/env/example-api/prod_east/cluster_replacements/auto_refresh",
        )


class AutoRefreshNotificationRenderingTest(SimpleTestCase):
    def test_stored_values_remain_inside_input_values(self):
        stored_values = [
            "",
            "sre@example.com, oncall@example.com",
            "x autofocus data-marker=changed",
            "x\tautofocus\ndata-marker=changed",
            'x" data-marker="<&\'test>',
        ]
        with patch.multiple(
            cluster_view,
            environs_helper=DEFAULT,
            clusters_helper=DEFAULT,
            autoscaling_groups_helper=DEFAULT,
            get_cluster_name=DEFAULT,
            get_messages=DEFAULT,
        ) as mocks:
            mocks["environs_helper"].get_env_by_stage.return_value = {
                "envName": "example",
                "stageName": "prod",
            }
            clusters = mocks["clusters_helper"]
            clusters.get_cluster_replacement_status.return_value = {
                "clusterRollingUpdateStatuses": []
            }
            clusters.get_cluster.return_value = {"autoRefresh": True, "lastUpdate": 0}
            clusters.get_cluster_auto_refresh_config.return_value = {
                "config": {"maxHealthyPercentage": 110, "minHealthyPercentage": 100}
            }
            mocks["autoscaling_groups_helper"].get_config_history.return_value = []
            mocks["get_cluster_name"].return_value = "example-prod"
            mocks["get_messages"].return_value = []
            for value in stored_values:
                with self.subTest(value=value):
                    mocks["autoscaling_groups_helper"].get_group_info.return_value = {
                        "groupInfo": {"emailRecipients": value, "chatroom": value}
                    }

                    response = cluster_view.gen_auto_cluster_refresh_view(
                        RequestFactory().get("/"), "example", "prod"
                    )

                    parser = NotificationInputParser()
                    parser.feed(response.content.decode())
                    for field in ("emails", "slack_channels"):
                        attributes = parser.inputs[field]
                        self.assertEqual(
                            attributes["value"],
                            cluster_view.sanitize_slack_email_input(value),
                        )
                        expected = {
                            "type",
                            "id",
                            "name",
                            "maxlength",
                            "size",
                            "placeholder",
                            "value",
                            "multiple" if field == "emails" else "pattern",
                        }
                        self.assertEqual(set(attributes), expected)
