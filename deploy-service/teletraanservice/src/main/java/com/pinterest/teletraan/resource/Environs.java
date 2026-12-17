/**
 * Copyright (c) 2016-2024 Pinterest, Inc.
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
package com.pinterest.teletraan.resource;

import com.google.common.base.Optional;
import com.pinterest.deployservice.bean.EnvironBean;
import com.pinterest.deployservice.bean.TagBean;
import com.pinterest.deployservice.bean.TagTargetType;
import com.pinterest.deployservice.bean.TagValue;
import com.pinterest.deployservice.bean.TeletraanPrincipalRole;
import com.pinterest.deployservice.bean.UserRolesBean;
import com.pinterest.deployservice.common.EntitlementEnforcementProvider;
import com.pinterest.deployservice.dao.EnvironDAO;
import com.pinterest.deployservice.dao.UserRolesDAO;
import com.pinterest.deployservice.handler.EnvTagHandler;
import com.pinterest.deployservice.handler.EnvironHandler;
import com.pinterest.deployservice.handler.TagHandler;
import com.pinterest.teletraan.TeletraanServiceContext;
import com.pinterest.teletraan.universal.security.ResourceAuthZInfo;
import com.pinterest.teletraan.universal.security.ResourceAuthZInfo.Location;
import com.pinterest.teletraan.universal.security.bean.AuthZResource;
import com.pinterest.teletraan.universal.security.bean.UserPrincipal;
import io.swagger.annotations.*;
import java.net.URI;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import javax.annotation.security.RolesAllowed;
import javax.validation.Valid;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import javax.ws.rs.*;
import javax.ws.rs.core.*;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RolesAllowed(TeletraanPrincipalRole.Names.READ)
@Path("/v1/envs")
@Api(tags = "Environments")
@SwaggerDefinition(
        tags = {
            @Tag(name = "Environments", description = "Environment info APIs"),
        })
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class Environs {
    public enum ActionType {
        ENABLE,
        DISABLE
    }

    private static final Logger LOG = LoggerFactory.getLogger(Environs.class);
    private static final int DEFAULT_INDEX = 1;
    private static final int DEFAULT_SIZE = 30;
    private EnvironDAO environDAO;
    private EnvironHandler environHandler;
    private TagHandler tagHandler;
    private UserRolesDAO userRolesDAO;
    private com.pinterest.teletraan.handler.EnvironmentHandler environmentHandler;
    // Shared so the provider's file-read caches survive across the per-request resource instances
    // Jersey creates; a per-instance provider would rebuild an empty cache on every request.
    private static final EntitlementEnforcementProvider DEFAULT_ENTITLEMENT_ENFORCEMENT_PROVIDER =
            new EntitlementEnforcementProvider();
    private EntitlementEnforcementProvider entitlementEnforcementProvider =
            DEFAULT_ENTITLEMENT_ENFORCEMENT_PROVIDER;

    public Environs(@Context TeletraanServiceContext context) throws Exception {
        environDAO = context.getEnvironDAO();
        environHandler = new EnvironHandler(context);
        tagHandler = new EnvTagHandler(context);
        userRolesDAO = context.getUserRolesDAO();
        environmentHandler = new com.pinterest.teletraan.handler.EnvironmentHandler(context);
    }

    /**
     * Visible for testing: override the entitlement enforcement gate (kill switch + onboarding).
     */
    void setEntitlementEnforcementProvider(EntitlementEnforcementProvider provider) {
        this.entitlementEnforcementProvider = provider;
    }

    @GET
    @Path("/{id : [a-zA-Z0-9\\-_]+}")
    @ApiOperation(
            value = "Get environment object",
            notes = "Returns an environment object given an environment id",
            response = EnvironBean.class)
    public EnvironBean get(
            @ApiParam(value = "Environment id", required = true) @PathParam("id") String id)
            throws Exception {
        EnvironBean environBean = environDAO.getById(id);
        if (environBean == null) {
            throw new WebApplicationException(
                    String.format("Environment %s does not exist.", id), Response.Status.NOT_FOUND);
        }
        entitlementEnforcementProvider.applyUseEntitlements(environBean);
        return environBean;
    }

    @GET
    @Path("/names")
    public List<String> get(
            @QueryParam("nameFilter") Optional<String> nameFilter,
            @QueryParam("pageIndex") Optional<Integer> pageIndex,
            @QueryParam("pageSize") Optional<Integer> pageSize)
            throws Exception {
        return environDAO.getAllEnvNames(
                nameFilter.or(""), pageIndex.or(DEFAULT_INDEX), pageSize.or(DEFAULT_SIZE));
    }

    @GET
    @Path("/ids")
    public Collection<String> getIds() throws Exception {
        return environDAO.getAllEnvIds();
    }

    @GET
    @Path("/sidecars")
    @ApiOperation(
            value = "Get all sidecar environment objects",
            notes = "Returns a list of sidecar environment objects",
            response = EnvironBean.class,
            responseContainer = "List")
    public List<EnvironBean> getAllSidecars() throws Exception {
        return environDAO.getAllSidecarEnvs();
    }

    @GET
    @ApiOperation(
            value = "Get all environment objects",
            notes = "Returns a list of environment objects related to the given environment name",
            response = EnvironBean.class,
            responseContainer = "List")
    public List<EnvironBean> getAll(
            @ApiParam(value = "Environment name", required = true) @QueryParam("envName")
                    String envName,
            @QueryParam("groupName") String groupName,
            @QueryParam("stageType") String stageType)
            throws Exception {
        final List<EnvironBean> result;
        if (!StringUtils.isBlank(envName)) {
            final List<EnvironBean> envs = environDAO.getByName(envName);
            if (!StringUtils.isBlank(stageType)) {
                result =
                        envs.stream()
                                .filter(
                                        e ->
                                                StringUtils.equalsIgnoreCase(
                                                        e.getStage_type().toString(), stageType))
                                .collect(Collectors.toList());
            } else {
                result = envs;
            }
        } else if (!StringUtils.isEmpty(groupName)) {
            result = environDAO.getEnvsByGroups(Arrays.asList(groupName));
        } else {
            result = environDAO.getAllEnvs();
        }
        entitlementEnforcementProvider.applyUseEntitlements(result);
        return result;
    }

    @POST
    @ApiOperation(
            value = "Create environment",
            notes = "Creates a new environment given an environment object",
            response = Response.class)
    @RolesAllowed(TeletraanPrincipalRole.Names.WRITE)
    @ResourceAuthZInfo(type = AuthZResource.Type.ENV_STAGE, idLocation = Location.BODY)
    public Response create(
            @Context SecurityContext sc,
            @Context UriInfo uriInfo,
            @ApiParam(value = "Environment object to create in database", required = true) @Valid
                    EnvironBean environBean)
            throws Exception {
        try {
            environBean.validate();
        } catch (IllegalArgumentException e) {
            throw new WebApplicationException("Environment bean validation failed", e);
        }

        environmentHandler.validateSystemPriorityPermission(
                sc.getUserPrincipal(),
                environBean.getEnv_name(),
                environBean.getStage_name(),
                environBean.getSystem_priority());

        if (StringUtils.isNotEmpty(environBean.getCluster_name())) {
            // Check against a bean that only names the new stage: the request's id is
            // caller-supplied and is replaced when the stage is created.
            EnvironBean newEnvironBean = new EnvironBean();
            newEnvironBean.setEnv_name(environBean.getEnv_name());
            newEnvironBean.setStage_name(environBean.getStage_name());
            environmentHandler.validateClusterClaim(
                    sc.getUserPrincipal(), newEnvironBean, environBean.getCluster_name());
        }

        String operator = sc.getUserPrincipal().getName();
        String envName = environBean.getEnv_name();
        List<EnvironBean> environBeans = environDAO.getByName(envName);
        String id = environHandler.createEnvStage(environBean, operator);
        if (sc.getUserPrincipal() instanceof UserPrincipal
                && CollectionUtils.isEmpty(environBeans)) {
            // This is the first stage for this env, let's make operator ADMIN of this env
            UserRolesBean rolesBean = new UserRolesBean();
            rolesBean.setResource_id(environBean.getEnv_name());
            rolesBean.setResource_type(AuthZResource.Type.ENV);
            rolesBean.setRole(TeletraanPrincipalRole.ADMIN);
            rolesBean.setUser_name(operator);
            userRolesDAO.insert(rolesBean);
            LOG.info("Make {} admin for the new env {}", operator, envName);
        }
        LOG.info("Successfully created env stage {} by {}.", environBean, operator);
        UriBuilder ub = uriInfo.getAbsolutePathBuilder();
        URI buildUri = ub.path(environBean.getEnv_name()).path(environBean.getStage_name()).build();
        environBean = environDAO.getById(id);
        return Response.created(buildUri).entity(environBean).build();
    }

    @POST
    @Path("/actions")
    @RolesAllowed(TeletraanPrincipalRole.Names.EXECUTE)
    @ResourceAuthZInfo(type = AuthZResource.Type.SYSTEM)
    @ApiOperation(
            value = "Enable/disable all environments",
            notes =
                    "Enable/disable all new deploy and configuration changes for every environments")
    public void action(
            @Context SecurityContext sc,
            @NotNull @QueryParam("actionType") ActionType actionType,
            @NotEmpty @QueryParam("description") String description)
            throws Exception {
        String operator = sc.getUserPrincipal().getName();
        TagBean tagBean = new TagBean();
        switch (actionType) {
            case ENABLE:
                environHandler.enableAll(operator);
                tagBean.setValue(TagValue.ENABLE_ENV);
                break;
            case DISABLE:
                environHandler.disableAll(operator);
                tagBean.setValue(TagValue.DISABLE_ENV);
                break;
            default:
                throw new WebApplicationException("No action found.", Response.Status.BAD_REQUEST);
        }

        tagBean.setTarget_type(TagTargetType.TELETRAAN);
        tagBean.setComments(description);
        tagHandler.createTag(tagBean, operator);
        LOG.info(
                String.format(
                        "Successfully updated actions %s for all envs by %s",
                        actionType, operator));
    }
}
