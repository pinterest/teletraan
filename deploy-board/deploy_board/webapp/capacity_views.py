# Copyright 2016 Pinterest, Inc.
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

# -*- coding: utf-8 -*-
"""Collection of all env promote config views"""

import base64
import json
import logging
from django.http import Http404, HttpResponse
from django.middleware.csrf import get_token
from django.shortcuts import render
from django.views.generic import View
from .common import get_env_groups, get_all_stages
from .helpers import (
    environs_helper,
    clusters_helper,
    autoscaling_groups_helper,
    placements_helper,
)
from .helpers import baseimages_helper
from deploy_board.settings import (
    IS_PINTEREST,
    CONFLICTING_DEPLOY_SERVICE_WIKI_URL,
    ENTITLEMENTS_UI_LINK,
    ENTITLEMENT_SUPPORT,
)


logger = logging.getLogger(__name__)


def _build_emergency_prefill_token(env_name, stage_name):
    """Build the ``prefill`` query-param value for the Emergency Entitlement CTA.

    Matches pinconsole's ``buildPrefillToken`` in ``EntitlementsRequestForm.tsx``
    (compact JSON, base64url-encoded, no padding). Pre-checks the Emergency
    toggle and pre-selects the service, which pinconsole cascades through to
    auto-populate Project, Budget Org, and any matching existing entitlement.
    """
    payload = json.dumps(
        {
            "emergencyRequest": True,
            "service": "{0}-{1}".format(env_name, stage_name),
        },
        separators=(",", ":"),
    )
    return (
        base64.urlsafe_b64encode(payload.encode("utf-8")).rstrip(b"=").decode("ascii")
    )


class EnvCapacityConfigView(View):
    def get(self, request, name, stage):
        # cluster manager
        provider_list = None
        basic_cluster_info = None
        create_new = False
        adv = False
        env = environs_helper.get_env_by_stage(request, name, stage)
        if env is None:
            raise Http404("Environment %s/%s does not exist." % (name, stage))
        cluster_name = env.get("clusterName")
        termination_limit = env.get("terminationLimit")
        placements = None
        is_managed_resource = False
        if IS_PINTEREST:
            provider_list = baseimages_helper.get_all_providers(request)
            basic_cluster_info = clusters_helper.get_cluster(request, cluster_name)
            if basic_cluster_info:
                base_image_id = basic_cluster_info.get("baseImageId")
                base_image = baseimages_helper.get_by_id(request, base_image_id)
                asg_cluster = autoscaling_groups_helper.get_group_info(
                    request, cluster_name
                )
                basic_cluster_info["asg_info"] = asg_cluster
                basic_cluster_info["base_image_info"] = base_image
                is_managed_resource = basic_cluster_info.get("isManagedResource", False)
                try:
                    account_id = basic_cluster_info.get("accountId")
                    placements = placements_helper.get_simplified_by_ids(
                        request,
                        account_id,
                        basic_cluster_info["placement"],
                        basic_cluster_info["provider"],
                        basic_cluster_info["cellName"],
                    )
                except Exception as e:
                    logger.warning("Failed to get placements: {}".format(e))

            params = request.GET
            if params.get("adv"):
                adv = params.get("adv")
            if params.get("create_new"):
                create_new = params.get("create_new")

        is_ajax = request.headers.get("x-requested-with") == "XMLHttpRequest"
        if is_ajax:
            # return data for ajax calls
            hosts = environs_helper.get_env_capacity(
                request, name, stage, capacity_type="HOST"
            )
            groups = get_env_groups(request, name, stage)
            if cluster_name in groups:
                groups.remove(cluster_name)
            info = {
                "env": env,
                "hosts": hosts,
                "groups": groups,
                "csrf_token": get_token(request),
                "is_pinterest": IS_PINTEREST,
                "provider_list": provider_list,
                "basic_cluster_info": basic_cluster_info,
                "adv": adv,
                "create_new": create_new,
                "placements": placements,
            }
            return HttpResponse(json.dumps(info), content_type="application/json")

        # otherwise, return a page
        envs = environs_helper.get_all_env_stages(request, name)
        stages, env = get_all_stages(envs, stage)
        hosts = environs_helper.get_env_capacity(
            request, name, stage, capacity_type="HOST"
        )
        groups = get_env_groups(request, name, stage)

        if cluster_name in groups:
            groups.remove(cluster_name)
        data = {
            "envs": envs,
            "env": env,
            "all_stage_types": sorted(environs_helper.STAGE_TYPES),
            "stages": stages,
            "hosts": hosts,
            "groups": groups,
            "is_pinterest": IS_PINTEREST,
            "provider_list": provider_list,
            "basic_cluster_info": basic_cluster_info,
            "adv": adv,
            "create_new": create_new,
            "placements": placements,
            "termination_limit": termination_limit,
            "cluster_name": cluster_name,
            "conflicting_deploy_service_wiki_url": CONFLICTING_DEPLOY_SERVICE_WIKI_URL,
            "is_managed_resource": is_managed_resource,
            "entitlements_ui_link": ENTITLEMENTS_UI_LINK,
            "entitlement_support": ENTITLEMENT_SUPPORT,
            "emergency_prefill_token": _build_emergency_prefill_token(name, stage),
        }
        data["info"] = json.dumps(data)
        return render(request, "configs/capacity.html", data)

    def post(self, request, name, stage):
        logger.info("Post to capacity with data {0}".format(request.body))
        data = json.loads(request.body)
        hosts = data.get("hosts")
        if hosts is not None:
            environs_helper.update_env_capacity(
                request, name, stage, capacity_type="HOST", data=hosts
            )

        groups = data.get("groups")
        if groups is not None:
            environs_helper.update_env_capacity(
                request, name, stage, capacity_type="GROUP", data=groups
            )

        return self.get(request, name, stage)
