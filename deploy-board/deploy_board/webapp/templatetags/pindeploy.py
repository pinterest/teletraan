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

"""Safe rendering of PinDeploy pipeline links."""

import ipaddress
import re
import unicodedata
from urllib.parse import urlsplit

from django import template
from django.utils.html import escape, format_html

register = template.Library()
_HOST_LABEL = re.compile(r"^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$")
_INVALID_URL_CHARS = re.compile(r'[<>"{}|^`\\]|%(?![0-9a-fA-F]{2})')


def _is_pipeline_url(value):
    if not isinstance(value, str) or not value:
        return False
    if _INVALID_URL_CHARS.search(value) or any(
        c.isspace() or unicodedata.category(c) == "Cc" for c in value
    ):
        return False
    try:
        parts = urlsplit(value)
        host = parts.hostname
        if parts.scheme not in ("http", "https") or not host or "@" in parts.netloc:
            return False
        if parts.netloc.endswith(":") or (parts.port or 0) > 65535:
            return False
        if "[" in parts.netloc or ":" in host:
            ipaddress.IPv6Address(host)
            suffix = parts.netloc.partition("]")[2]
            return parts.netloc.startswith("[") and (
                not suffix or re.fullmatch(r":[0-9]+", suffix) is not None
            )
        host = host.encode("idna").decode("ascii")
        if host.endswith("."):
            host = host[:-1]
        return len(host) <= 253 and all(
            _HOST_LABEL.fullmatch(label) for label in host.split(".")
        )
    except ValueError:
        return False


@register.simple_tag
def pindeploy_pipeline_link(value):
    if not _is_pipeline_url(value):
        return "pipeline"
    return format_html(
        '<a href="{}" target="_blank" rel="noopener">pipeline</a>', escape(value)
    )
