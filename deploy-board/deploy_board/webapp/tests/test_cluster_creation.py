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

from unittest.mock import patch

from django.test import RequestFactory, SimpleTestCase

from deploy_board.webapp import cluster_view
from deploy_board.webapp.helpers.exceptions import (
    NotAuthorizedException,
    TeletraanException,
)


class ClusterCreationTest(SimpleTestCase):
    views = (
        (cluster_view.EnvCapacityBasicCreateView, "create_cluster_with_env"),
        (cluster_view.EnvCapacityAdvCreateView, "create_cluster"),
    )

    def setUp(self):
        self.request = RequestFactory().post(
            "/clusters",
            '{"statefulStatus": "STATELESS"}',
            content_type="application/json",
        )

    def test_binding_rejection_preserves_capacity(self):
        for view, _ in self.views:
            with (
                self.subTest(view=view.__name__),
                patch.object(cluster_view, "environs_helper") as env,
            ):
                env.update_env_basic_config.side_effect = NotAuthorizedException(
                    "denied"
                )

                response = view().post(self.request, "env", "prod")

                self.assertEqual(response.status_code, 403)
                env.add_env_capacity.assert_not_called()
                env.remove_env_capacity.assert_not_called()

    def test_provider_failure_only_removes_capacity_added_by_request(self):
        for view, provider_method in self.views:
            for had_capacity in (False, True):
                with (
                    self.subTest(view=view.__name__, had_capacity=had_capacity),
                    patch.object(cluster_view, "environs_helper") as env,
                    patch.object(
                        cluster_view.clusters_helper,
                        provider_method,
                        side_effect=TeletraanException("creation failed"),
                    ),
                ):
                    env.get_env_capacity.return_value = (
                        ["env-prod"] if had_capacity else []
                    )

                    response = view().post(self.request, "env", "prod")

                    self.assertEqual(response.status_code, 500)
                    expected_calls = 0 if had_capacity else 1
                    self.assertEqual(env.add_env_capacity.call_count, expected_calls)
                    self.assertEqual(env.remove_env_capacity.call_count, expected_calls)

    def test_creation_with_new_capacity_calls_provider(self):
        for view, provider_method in self.views:
            with (
                self.subTest(view=view.__name__),
                patch.object(cluster_view, "environs_helper") as env,
                patch.object(cluster_view.clusters_helper, provider_method) as create,
            ):
                env.get_env_capacity.return_value = []

                response = view().post(self.request, "env", "prod")

                self.assertEqual(response.status_code, 200)
                env.add_env_capacity.assert_called_once()
                create.assert_called_once()
                env.remove_env_capacity.assert_not_called()
