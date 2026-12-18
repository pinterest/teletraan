/**
 * Copyright (c) 2025 Pinterest, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.pinterest.teletraan.handler;

import com.pinterest.deployservice.bean.ClusterInfoPublicIdsBean;
import com.pinterest.deployservice.bean.EnvType;
import com.pinterest.deployservice.bean.EnvironBean;
import com.pinterest.deployservice.bean.TeletraanPrincipalRole;
import com.pinterest.deployservice.common.Constants;
import com.pinterest.deployservice.dao.EnvironDAO;
import com.pinterest.deployservice.dao.GroupDAO;
import com.pinterest.deployservice.dao.HostDAO;
import com.pinterest.deployservice.handler.ConfigHistoryHandler;
import com.pinterest.deployservice.handler.EnvironHandler;
import com.pinterest.deployservice.rodimus.RodimusManager;
import com.pinterest.teletraan.TeletraanServiceContext;
import com.pinterest.teletraan.config.AuthorizationFactory;
import com.pinterest.teletraan.resource.EnvCapacities.CapacityType;
import com.pinterest.teletraan.resource.Utils;
import com.pinterest.teletraan.universal.security.TeletraanAuthorizer;
import com.pinterest.teletraan.universal.security.bean.AuthZResource;
import com.pinterest.teletraan.universal.security.bean.TeletraanPrincipal;
import java.security.Principal;
import java.util.*;
import java.util.regex.Pattern;
import javax.ws.rs.ClientErrorException;
import javax.ws.rs.ForbiddenException;
import javax.ws.rs.WebApplicationException;
import javax.ws.rs.core.Response;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Helper class for handling common operations related to environments. */
public class EnvironmentHandler {

    private static final Logger LOG = LoggerFactory.getLogger(EnvironmentHandler.class);
    // Rodimus cluster paths accept [a-zA-Z0-9\-_]+; environs.cluster_name is VARCHAR(128).
    private static final Pattern CLUSTER_NAME_PATTERN = Pattern.compile("[a-zA-Z0-9\\-_]{1,128}");

    private final ConfigHistoryHandler configHistoryHandler;
    private final EnvironDAO environDAO;
    private final EnvironHandler environHandler;
    private final GroupDAO groupDAO;
    private final HostDAO hostDAO;
    private final RodimusManager rodimusManager;
    private final AuthorizationFactory authorizationFactory;
    private final TeletraanServiceContext context;

    public EnvironmentHandler(TeletraanServiceContext context) {
        configHistoryHandler = new ConfigHistoryHandler(context);
        environDAO = context.getEnvironDAO();
        environHandler = new EnvironHandler(context);
        groupDAO = context.getGroupDAO();
        hostDAO = context.getHostDAO();
        rodimusManager = context.getRodimusManager();
        authorizationFactory = context.getAuthorizationFactory();
        this.context = context;
    }

    public void createCapacityForHostOrGroup(
            String operator,
            String envName,
            String stageName,
            Optional<CapacityType> capacityType,
            String name,
            EnvironBean environBean)
            throws Exception {
        if (capacityType.orElse(CapacityType.GROUP) == CapacityType.GROUP) {
            groupDAO.addGroupCapacity(environBean.getEnv_id(), name);
        } else {
            groupDAO.addHostCapacity(environBean.getEnv_id(), name);
        }
        LOG.info(
                "Successfully added {} to env {}/{} capacity config by {}.",
                name,
                envName,
                stageName,
                operator);
    }

    public void updateEnvironment(
            Principal principal,
            String operator,
            String envName,
            String stageName,
            EnvironBean updateEnvironBean)
            throws Exception {
        EnvironBean originEnvironBean = Utils.getEnvStage(environDAO, envName, stageName);
        // treat null as false
        boolean originalIsSox =
                originEnvironBean.getIs_sox() != null && originEnvironBean.getIs_sox();

        if (updateEnvironBean.getIs_sox() == null) {
            updateEnvironBean.setIs_sox(originalIsSox);
        } else if (!updateEnvironBean.getIs_sox().equals(originalIsSox)) {
            throw new WebApplicationException(
                    "Modification of isSox flag is not allowed!", Response.Status.FORBIDDEN);
        }

        Integer originalSystemPriority = originEnvironBean.getSystem_priority();
        Integer updateSystemPriority = updateEnvironBean.getSystem_priority();
        if (updateSystemPriority != null
                && !Objects.equals(updateSystemPriority, originalSystemPriority)) {
            validateSystemPriorityPermission(principal, envName, stageName, updateSystemPriority);
        }
        if (updateSystemPriority == null) {
            updateEnvironBean.setSystem_priority(originalSystemPriority);
        }

        String updateClusterName = updateEnvironBean.getCluster_name();
        if (StringUtils.isNotEmpty(updateClusterName)
                && !StringUtils.equalsIgnoreCase(
                        updateClusterName, originEnvironBean.getCluster_name())) {
            validateClusterClaim(principal, originEnvironBean, updateClusterName);
        }

        try {
            updateEnvironBean.validate();
            stageTypeValidate(originEnvironBean, updateEnvironBean);
        } catch (IllegalArgumentException e) {
            throw new WebApplicationException(e.toString(), Response.Status.BAD_REQUEST);
        }

        if (updateEnvironBean.getStage_type() == EnvType.DEV) {
            updateEnvironBean.setAllow_private_build(true);
        } else if (originEnvironBean.getStage_type() == EnvType.DEV) {
            updateEnvironBean.setAllow_private_build(false);
        }
        updateEnvironBean.setEnv_name(originEnvironBean.getEnv_name());
        updateEnvironBean.setStage_name(originEnvironBean.getStage_name());
        if (updateEnvironBean.getExternal_id() == null) {
            updateEnvironBean.setExternal_id(originEnvironBean.getExternal_id());
        }
        environHandler.updateStage(updateEnvironBean, operator);
        configHistoryHandler.updateConfigHistory(
                originEnvironBean.getEnv_id(),
                Constants.TYPE_ENV_GENERAL,
                updateEnvironBean,
                operator);
        configHistoryHandler.updateChangeFeed(
                Constants.CONFIG_TYPE_ENV,
                originEnvironBean.getEnv_id(),
                Constants.TYPE_ENV_GENERAL,
                operator,
                updateEnvironBean.getExternal_id());
        LOG.info(
                "Successfully updated env {}/{} with {} by {}.",
                envName,
                stageName,
                updateEnvironBean,
                operator);
    }

    private void stageTypeValidate(EnvironBean origBean, EnvironBean newBean) throws Exception {
        Map<EnvType, String> stageTypeCategory = new HashMap<>();
        stageTypeCategory.put(EnvType.DEFAULT, "PRODUCTION");
        stageTypeCategory.put(EnvType.PRODUCTION, "PRODUCTION");
        stageTypeCategory.put(EnvType.CONTROL, "PRODUCTION");
        stageTypeCategory.put(EnvType.CANARY, "PRODUCTION");
        stageTypeCategory.put(EnvType.STAGING, "NON-PRODUCTION");
        stageTypeCategory.put(EnvType.LATEST, "NON-PRODUCTION");
        stageTypeCategory.put(EnvType.DEV, "NON-PRODUCTION");

        if (origBean.getStage_type() == EnvType.DEFAULT && newBean.getStage_type() == null) {
            throw new IllegalArgumentException(
                    "Please update the Stage Type to a value other than DEFAULT.");
        } else if (newBean.getStage_type() == null) {
            // Request has no intention to change stage type, so set it to the current value
            // to avoid the default value being used.
            newBean.setStage_type(origBean.getStage_type());
        } else if (origBean.getStage_type() != EnvType.DEFAULT
                && origBean.getStage_type() != newBean.getStage_type()
                && stageTypeCategory.get(newBean.getStage_type()).equals("NON-PRODUCTION")
                && stageTypeCategory.get(origBean.getStage_type()).equals("PRODUCTION")) {
            throw new IllegalArgumentException(
                    "Modification of Production stage type (PRODUCTION, CANARY, CONTROL) is not allowed!");
        }
    }

    public void deleteCapacityForHostOrGroup(
            String operator,
            String envName,
            String stageName,
            Optional<CapacityType> capacityType,
            String name)
            throws Exception {
        EnvironBean envBean = Utils.getEnvStage(environDAO, envName, stageName);
        name = name.replace("\"", "");
        if (capacityType.orElse(CapacityType.GROUP) == CapacityType.GROUP) {
            LOG.info(
                    "Delete group {} from environment {} stage {} capacity",
                    name,
                    envName,
                    stageName);
            groupDAO.removeGroupCapacity(envBean.getEnv_id(), name);
            if (StringUtils.equalsIgnoreCase(envBean.getCluster_name(), name)) {
                LOG.info(
                        "Delete cluster {} from environment {} stage {}", name, envName, stageName);
                // The group is set to be the cluster
                environDAO.deleteCluster(envName, stageName);
            }
        } else {
            LOG.info(
                    "Delete host {} from environment {} stage {} capacity",
                    name,
                    envName,
                    stageName);
            groupDAO.removeHostCapacity(envBean.getEnv_id(), name);
        }
        LOG.info(
                "Successfully deleted {} from env {}/{} capacity config by {}.",
                name,
                envName,
                stageName,
                operator);
    }

    /**
     * Validates that the caller has ADMIN role for the given environment if systemPriority is being
     * set. This prevents privilege escalation via sidecar environment creation.
     *
     * @param principal The calling user/service principal (null for background jobs)
     * @param envName The environment name
     * @param stageName The stage name
     * @param systemPriority The systemPriority value being set (null is allowed)
     * @throws ForbiddenException if systemPriority > 0 and user is not ADMIN
     */
    public void validateSystemPriorityPermission(
            Principal principal, String envName, String stageName, Integer systemPriority) {
        if (systemPriority == null || systemPriority <= 0) {
            return;
        }

        if (principal == null) {
            return;
        }

        if (!(principal instanceof TeletraanPrincipal)) {
            throw new ForbiddenException(
                    "Setting systemPriority requires Teletraan admin privileges");
        }

        TeletraanPrincipal teletraanPrincipal = (TeletraanPrincipal) principal;
        TeletraanAuthorizer<TeletraanPrincipal> authorizer =
                authorizationFactory.createSecondaryAuthorizer(
                        context, teletraanPrincipal.getClass());

        AuthZResource envResource = new AuthZResource(envName, stageName);
        boolean isAdmin =
                authorizer.authorize(
                        teletraanPrincipal, TeletraanPrincipalRole.Names.ADMIN, envResource, null);

        if (!isAdmin) {
            throw new ForbiddenException(
                    String.format(
                            "Setting systemPriority requires ADMIN role on environment %s/%s. "
                                    + "Only Teletraan admins can create or modify sidecar environments.",
                            envName, stageName));
        }

        LOG.info(
                "User {} with ADMIN role is setting systemPriority={} for {}/{}",
                principal.getName(),
                systemPriority,
                envName,
                stageName);
    }

    /**
     * Rejects cluster names that Rodimus cannot address. Cluster names are interpolated into
     * Rodimus URLs, so anything outside the Rodimus path pattern is refused.
     */
    public static void validateClusterName(String clusterName) {
        if (clusterName == null || !CLUSTER_NAME_PATTERN.matcher(clusterName).matches()) {
            throw new WebApplicationException(
                    "clusterName must be 1-128 letters, digits, '-' or '_'",
                    Response.Status.BAD_REQUEST);
        }
    }

    /**
     * Validates that an infrastructure apply for {@code environBean} may act on {@code clusterName}
     * (BUG-319978).
     *
     * <p>An existing Rodimus cluster may be changed only through the environment it is bound to. A
     * cluster that does not exist yet may be created only if the environment may claim its name;
     * see {@link #validateClusterClaim}.
     *
     * @param clusterExists whether Rodimus already has a cluster named {@code clusterName}
     * @throws WebApplicationException 400 if the name is invalid
     * @throws ForbiddenException if the environment may not act on the cluster
     */
    public void validateInfraCluster(
            EnvironBean environBean, String clusterName, boolean clusterExists) throws Exception {
        if (!clusterExists) {
            validateClusterClaim(null, environBean, clusterName);
            return;
        }

        validateClusterName(clusterName);
        if (!StringUtils.equalsIgnoreCase(environBean.getCluster_name(), clusterName)
                || !isSameEnvironment(environBean, environDAO.getByCluster(clusterName))) {
            throw new ForbiddenException(
                    String.format(
                            "Cluster %s is not bound to env %s/%s",
                            clusterName, environBean.getEnv_name(), environBean.getStage_name()));
        }
    }

    /**
     * Validates that {@code environBean} may bind {@code clusterName} as its cluster (BUG-319978).
     *
     * <p>Binding makes the environment the cluster's owner: capacity checks, main-environment
     * lookups and Rodimus resolve the cluster's hosts to it. The name must not be bound to another
     * environment. Binding an existing cluster or a group with hosts also requires WRITE on the
     * group itself. Capacity membership records deployment targets and grants no group privileges.
     *
     * @param environBean the environment claiming the cluster; its env_id is null if it does not
     *     exist yet
     * @throws WebApplicationException 400 if the name is invalid
     * @throws ForbiddenException if the cluster belongs to, or is in use by, something else
     */
    public void validateClusterClaim(
            Principal principal, EnvironBean environBean, String clusterName) throws Exception {
        validateClusterName(clusterName);
        EnvironBean owner = environDAO.getByCluster(clusterName);
        if (owner != null) {
            if (!isSameEnvironment(environBean, owner)) {
                throw new ForbiddenException(
                        String.format(
                                "Cluster %s is bound to env %s/%s",
                                clusterName, owner.getEnv_name(), owner.getStage_name()));
            }
            return;
        }

        for (EnvironBean groupEnv :
                environDAO.getEnvsByGroups(Collections.singletonList(clusterName))) {
            if (!isSameEnvironment(environBean, groupEnv) && !isSidecarEnvironment(groupEnv)) {
                throw new ForbiddenException(
                        String.format(
                                "Group %s is already capacity of env %s/%s",
                                clusterName, groupEnv.getEnv_name(), groupEnv.getStage_name()));
            }
        }
        if ((hostDAO.getGroupSize(clusterName) > 0
                        || getRodimusClusterIfPresent(clusterName) != null)
                && !canWriteGroup(principal, clusterName)) {
            throw new ForbiddenException(
                    String.format(
                            "Binding existing group %s requires WRITE on that group", clusterName));
        }
    }

    private boolean canWriteGroup(Principal principal, String clusterName) {
        if (!(principal instanceof TeletraanPrincipal)) {
            return false;
        }
        TeletraanPrincipal teletraanPrincipal = (TeletraanPrincipal) principal;
        TeletraanAuthorizer<TeletraanPrincipal> authorizer =
                authorizationFactory.createSecondaryAuthorizer(
                        context, teletraanPrincipal.getClass());
        return authorizer.authorize(
                teletraanPrincipal,
                TeletraanPrincipalRole.Names.WRITE,
                new AuthZResource(clusterName, AuthZResource.Type.GROUP),
                null);
    }

    public ClusterInfoPublicIdsBean getRodimusClusterIfPresent(String clusterName)
            throws Exception {
        validateClusterName(clusterName);
        try {
            return rodimusManager.getClusterInfoPublicIdsBean(clusterName);
        } catch (ClientErrorException e) {
            if (e.getResponse().getStatus() == Response.Status.NOT_FOUND.getStatusCode()) {
                return null;
            }
            throw e;
        }
    }

    private static boolean isSameEnvironment(EnvironBean a, EnvironBean b) {
        return b != null && a.getEnv_id() != null && a.getEnv_id().equals(b.getEnv_id());
    }

    private static boolean isSidecarEnvironment(EnvironBean environBean) {
        return environBean.getSystem_priority() != null && environBean.getSystem_priority() > 0;
    }
}
