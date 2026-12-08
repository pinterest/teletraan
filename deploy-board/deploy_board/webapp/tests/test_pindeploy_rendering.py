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

from django.template.loader import render_to_string
from django.test import RequestFactory, SimpleTestCase
from django.utils.html import escape


class PipelineBannerTest(SimpleTestCase):
    templates = (
        "environs/env_landing.html",
        "deploys/confirm_deploy.tmpl",
        "deploys/confirm_override.tmpl",
        "deploys/confirm_promote.tmpl",
        "deploys/confirm_rollback.tmpl",
    )

    def render_banner(self, template, pipeline):
        return render_to_string(
            template,
            {
                "env": {"envName": "example", "stageName": "prod", "state": "NORMAL"},
                "env_promote": {"predStage": None},
                "pindeploy_config": {"isPindeploy": True, "pipeline": pipeline},
            },
            request=RequestFactory().get("/env/example/prod/deploy/"),
        )

    def test_banner_renders_valid_http_links(self):
        for template in self.templates:
            for url in (
                "https://pipeline.example/path?a=1&b=2",
                "http://internal:8080/path",
                "http://[::1]:8080/path",
                "https://bücher.example:8443/path",
                "https://xn--bcher-kva.example/path",
            ):
                with self.subTest(template=template, url=url):
                    html = self.render_banner(template, url)
                    self.assertIn(
                        f'<a href="{escape(url)}" target="_blank" rel="noopener">pipeline</a>',
                        html,
                    )

    def test_banner_omits_links_for_invalid_stored_urls(self):
        for template in self.templates:
            for url in (
                "ftp://pipeline.example/path",
                "//pipeline.example/path",
                "https://user@pipeline.example/path",
                "https://pipeline.example/space here",
                "https://pipeline.example/line\nbreak",
                "https://pipeline.example/\\path",
                "https://pipeline.example/%zz",
                "https://pipeline.example:65536/path",
                "https://[pipeline.example]/path",
                "https://",
                None,
            ):
                with self.subTest(template=template, url=url):
                    html = self.render_banner(template, url)
                    self.assertIn("this pipeline.", html)
                    self.assertIn("Creating a deployment from other sources", html)
                    self.assertNotIn(">pipeline</a>", html)
