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
from django.urls import re_path
from . import cluster_view

urlpatterns = [
    re_path(r"^clouds/create_base_image/$", cluster_view.create_base_image),
    re_path(r"^clouds/baseimages/$", cluster_view.get_base_images),
    re_path(
        r"^clouds/baseimages/(?P<abstract_name>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_base_images_by_abstract_name,
    ),
    re_path(
        r"^clouds/baseimages/events/(?P<image_id>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_base_image_events,
    ),
    re_path(
        r"^clouds/baseimages/events/(?P<provider_name>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_base_image_events_by_provider_name,
    ),
    re_path(r"^clouds/get_image_names/$", cluster_view.get_image_names),
    re_path(
        r"^clouds/image_names/(?P<provider>[a-zA-Z0-9\-_\.]+)/(?P<cell>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_image_names_by_provider_and_cell,
    ),
    re_path(
        r"^clouds/image_names/(?P<provider>[a-zA-Z0-9\-_\.]+)/(?P<cell>[a-zA-Z0-9\-_\.]+)/(?P<arch>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_image_names_by_provider_and_cell_and_arch,
    ),
    re_path(
        r"^clouds/baseimages/(?P<provider>[a-zA-Z0-9\-_\.]+)/(?P<cell>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_images_by_provider_and_cell,
    ),
    re_path(
        r"^clouds/placements/(?P<provider>[a-zA-Z0-9\-_\.]+)/(?P<cell>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_placements_by_provider_and_cell,
    ),
    re_path(
        r"^clouds/securityzones/(?P<provider>[a-zA-Z0-9\-_\.]+)/(?P<cell>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_security_zones_by_provider_and_cell,
    ),
    re_path(r"^clouds/get_base_images/$", cluster_view.get_base_images_by_name),
    re_path(
        r"^clouds/get_base_images/(?P<name>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_base_images_by_name_json,
    ),
    re_path(
        r"^clouds/get_base_image_info/(?P<name>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_base_images_by_name_json,
    ),
    re_path(
        r"^clouds/demote_image/(?P<image_id>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.demote_image,
    ),
    re_path(
        r"^clouds/promote_image/(?P<image_id>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.promote_image,
    ),
    re_path(
        r"^clouds/cancel_image_update/(?P<image_id>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.cancel_image_update,
    ),
    re_path(r"^clouds/create_host_type/$", cluster_view.create_host_type),
    re_path(
        r"^clouds/create_host_type_mapping/$", cluster_view.create_host_type_mapping
    ),
    re_path(r"^clouds/modify_host_type/$", cluster_view.modify_host_type),
    re_path(
        r"^clouds/modify_host_type_mapping/$", cluster_view.modify_host_type_mapping
    ),
    re_path(r"^clouds/hosttypes/$", cluster_view.get_host_types),
    re_path(r"^clouds/hosttypesmapping/$", cluster_view.get_host_types_mapping),
    re_path(r"^clouds/get_host_types/$", cluster_view.get_host_types_by_provider),
    re_path(
        r"^clouds/get_host_types/(?P<arch>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_host_types_by_arch,
    ),
    re_path(r"^clouds/get_host_type_info/$", cluster_view.get_host_type_info),
    re_path(
        r"^clouds/get_host_type/(?P<host_type_id>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_host_type_by_id,
    ),
    re_path(
        r"^clouds/get_host_type_mapping/(?P<host_type_id>[a-zA-Z0-9\-_\.]+)/$",
        cluster_view.get_host_type_mapping_by_id,
    ),
    re_path(r"^clouds/create_security_zone/$", cluster_view.create_security_zone),
    re_path(r"^clouds/securityzones/$", cluster_view.get_security_zones),
    re_path(
        r"^clouds/get_security_zones/$", cluster_view.get_security_zones_by_provider
    ),
    re_path(r"^clouds/get_security_zone_info/$", cluster_view.get_security_zone_info),
    re_path(r"^clouds/create_placement/$", cluster_view.create_placement),
    re_path(r"^clouds/placements/$", cluster_view.get_placements),
    re_path(r"^clouds/get_placements/$", cluster_view.get_placements_by_provider),
    re_path(r"^clouds/get_placement_infos/$", cluster_view.get_placement_infos),
    re_path(
        r"^env/(?P<src_name>[a-zA-Z0-9\-_]+)/(?P<src_stage>[a-zA-Z0-9\-_]+)/config/clone_cluster/$",
        cluster_view.clone_cluster,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/config/delete_cluster/$",
        cluster_view.delete_cluster,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/launch_hosts/$",
        cluster_view.launch_hosts,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/terminate_hosts/$",
        cluster_view.terminate_hosts,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/force_terminate_hosts/$",
        cluster_view.force_terminate_hosts,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/start_replacement/$",
        cluster_view.start_cluster_replacement,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/$",
        cluster_view.gen_cluster_replacement_view,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/auto_refresh$",
        cluster_view.gen_auto_cluster_refresh_view,
        name="cluster_auto_refresh",
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/auto_refresh/config/submit$",
        cluster_view.submit_auto_refresh_config,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/auto_refresh/config/get$",
        cluster_view.get_auto_refresh_config,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/(?P<replacement_id>[a-zA-Z0-9\-_]+)/details/$",
        cluster_view.get_cluster_replacement_details,
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/cluster_replacements/(?P<action>cancel|pause|resume)/$",
        cluster_view.perform_cluster_replacement_action,
    ),
    # CMP specific util
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/config/cluster/capacity/$",
        cluster_view.ClusterCapacityUpdateView.as_view(),
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/config/newcapacity/$",
        cluster_view.EnvCapacityBasicCreateView.as_view(),
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/config/newcapacity/advanced/$",
        cluster_view.EnvCapacityAdvCreateView.as_view(),
    ),
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/config/cluster/config/$",
        cluster_view.ClusterConfigurationView.as_view(),
    ),
    # Base image history
    re_path(
        r"^env/(?P<name>[a-zA-Z0-9\-_]+)/(?P<stage>[a-zA-Z0-9\-_]+)/base_images/$",
        cluster_view.ClusterBaseImageHistoryView.as_view(),
    ),
]
