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

import com.pinterest.deployservice.bean.DeployBean;
import com.pinterest.deployservice.bean.DeployState;
import com.pinterest.deployservice.bean.EnvironBean;
import com.pinterest.deployservice.bean.ScheduleBean;
import com.pinterest.deployservice.bean.ScheduleState;
import com.pinterest.deployservice.bean.TeletraanPrincipalRole;
import com.pinterest.deployservice.common.CommonUtils;
import com.pinterest.deployservice.dao.DeployDAO;
import com.pinterest.deployservice.dao.EnvironDAO;
import com.pinterest.deployservice.dao.ScheduleDAO;
import com.pinterest.teletraan.TeletraanServiceContext;
import com.pinterest.teletraan.universal.security.ResourceAuthZInfo;
import com.pinterest.teletraan.universal.security.bean.AuthZResource;
import io.swagger.annotations.Api;
import java.util.EnumSet;
import java.util.Set;
import javax.annotation.security.RolesAllowed;
import javax.validation.Valid;
import javax.ws.rs.*;
import javax.ws.rs.core.Context;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.SecurityContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RolesAllowed(TeletraanPrincipalRole.Names.READ)
@Path("/v1/schedules")
@Api(tags = "Schedules")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class Schedules {
    private static final Logger LOG = LoggerFactory.getLogger(Schedules.class);
    private static final Set<DeployState> ACTIVE_DEPLOY_STATES =
            EnumSet.of(DeployState.RUNNING, DeployState.FAILING, DeployState.SUCCEEDING);
    private ScheduleDAO scheduleDAO;
    private EnvironDAO environDAO;
    private DeployDAO deployDAO;

    public Schedules(@Context TeletraanServiceContext context) {
        scheduleDAO = context.getScheduleDAO();
        environDAO = context.getEnvironDAO();
        deployDAO = context.getDeployDAO();
    }

    @GET
    @Path(
            "/{envName : [a-zA-Z0-9\\-_]+}/{stageName : [a-zA-Z0-9\\-_]+}/{scheduleId : [a-zA-Z0-9\\-_]+}")
    public ScheduleBean getSchedule(
            @Context SecurityContext sc,
            @PathParam("envName") String envName,
            @PathParam("stageName") String stageName,
            @PathParam("scheduleId") String scheduleId)
            throws Exception {
        ScheduleBean scheduleBean = scheduleDAO.getById(scheduleId);
        if (scheduleBean != null) {
            LOG.info("Schedule: {}", scheduleBean);
        }
        return scheduleBean;
    }

    @PUT
    @Path("/{envName : [a-zA-Z0-9\\-_]+}/{stageName : [a-zA-Z0-9\\-_]+}/schedules")
    @RolesAllowed(TeletraanPrincipalRole.Names.EXECUTE)
    @ResourceAuthZInfo(
            type = AuthZResource.Type.ENV_STAGE,
            idLocation = ResourceAuthZInfo.Location.PATH)
    @ResourceAuthZInfo(
            type = AuthZResource.Type.DEPLOY_SCHEDULE,
            idLocation = ResourceAuthZInfo.Location.PATH)
    public ScheduleBean updateSchedule(
            @Context SecurityContext sc,
            @PathParam("envName") String envName,
            @PathParam("stageName") String stageName,
            @Valid ScheduleBean bean)
            throws Exception {
        String operator = sc.getUserPrincipal().getName();
        EnvironBean envBean = environDAO.getByStage(envName, stageName);
        String scheduleId = envBean.getSchedule_id();
        String cooldownTimes = bean.getCooldown_times();
        String hostNumbers = bean.getHost_numbers();
        Integer totalSessions = bean.getTotal_sessions();
        if (totalSessions > 0) { // there is a schedule
            ScheduleBean scheduleBean = new ScheduleBean();
            scheduleBean.setState_start_time(System.currentTimeMillis());
            scheduleBean.setCooldown_times(cooldownTimes);
            scheduleBean.setHost_numbers(hostNumbers);
            scheduleBean.setTotal_sessions(totalSessions);
            LOG.info("Schedule: {}", scheduleBean);
            if (scheduleId == null) {
                scheduleId = CommonUtils.getBase64UUID();
                scheduleBean.setId(scheduleId);
                // Insert before attaching: readers of env.schedule_id expect the row to exist.
                scheduleDAO.insert(scheduleBean);
                // Targeted update: envBean was read before this point and may be stale
                // (e.g. a deploy may have changed deploy_id since).
                environDAO.updateScheduleId(envName, stageName, scheduleId);
                startIfDeployActive(envName, stageName, scheduleBean);
                LOG.info(
                        "Successfully inserted one env {} ({})'s schedule by {}: {}",
                        envName,
                        stageName,
                        operator,
                        scheduleBean);
            } else {
                scheduleBean.setId(scheduleId);
                scheduleDAO.update(scheduleBean, scheduleId);
                LOG.info(
                        "Successfully updated one env {} ({})'s schedule by {}: {}",
                        envName,
                        stageName,
                        operator,
                        scheduleBean);
            }
            return scheduleBean;
        }
        if (scheduleId != null) { // there are no sessions, so delete the schedule
            scheduleDAO.delete(scheduleId);
            environDAO.deleteSchedule(envName, stageName);
            LOG.info(
                    "Successfully deleted env {} ({})'s schedule by {}",
                    envName,
                    stageName,
                    operator);
        }
        return null;
    }

    /**
     * Starts a just-attached schedule when the stage's current deploy is already active. A deploy
     * starts the attached schedule (DeployHandler.resetSchedule); one created before the schedule
     * was attached found none, and would otherwise leave this schedule NOT_STARTED. Must run after
     * the attach: DeployHandler.startPendingSchedule covers a deploy that commits after this read.
     */
    private void startIfDeployActive(String envName, String stageName, ScheduleBean scheduleBean)
            throws Exception {
        String deployId = environDAO.getByStage(envName, stageName).getDeploy_id();
        DeployBean deploy = deployId == null ? null : deployDAO.getById(deployId);
        if (deploy == null || !ACTIVE_DEPLOY_STATES.contains(deploy.getState())) {
            return;
        }
        ScheduleBean start = new ScheduleBean();
        start.setId(scheduleBean.getId());
        start.setState(ScheduleState.RUNNING);
        start.setCurrent_session(1);
        start.setState_start_time(System.currentTimeMillis());
        scheduleDAO.update(start, scheduleBean.getId());
        scheduleBean.setState(start.getState());
        scheduleBean.setCurrent_session(start.getCurrent_session());
        scheduleBean.setState_start_time(start.getState_start_time());
        LOG.info(
                "Started env {} ({})'s new schedule {} for active deploy {}",
                envName,
                stageName,
                scheduleBean.getId(),
                deployId);
    }

    @PUT
    @Path("/{envName : [a-zA-Z0-9\\-_]+}/{stageName : [a-zA-Z0-9\\-_]+}/override")
    @RolesAllowed(TeletraanPrincipalRole.Names.EXECUTE)
    @ResourceAuthZInfo(
            type = AuthZResource.Type.ENV_STAGE,
            idLocation = ResourceAuthZInfo.Location.PATH)
    @ResourceAuthZInfo(
            type = AuthZResource.Type.DEPLOY_SCHEDULE,
            idLocation = ResourceAuthZInfo.Location.PATH)
    public void overrideSession(
            @Context SecurityContext sc,
            @PathParam("envName") String envName,
            @PathParam("stageName") String stageName,
            @QueryParam("sessionNumber") Integer sessionNumber)
            throws Exception {
        EnvironBean envBean = environDAO.getByStage(envName, stageName);
        String scheduleId = envBean.getSchedule_id();
        if (scheduleId == null) {
            LOG.info("Cannot override session, env {} has no schedule set", envName);
            return;
        }
        ScheduleBean scheduleBean = scheduleDAO.getById(scheduleId);
        Integer currentSession = scheduleBean.getCurrent_session();
        Integer totalSessions = scheduleBean.getTotal_sessions();
        if (!sessionNumber.equals(currentSession)) {
            LOG.info(
                    "Overriding session {} is now invalid as deploy is already on session {}",
                    sessionNumber,
                    currentSession);
            return;
        }
        if (sessionNumber.equals(totalSessions)) {
            scheduleBean.setState(ScheduleState.FINAL);
            LOG.info(
                    "Overridden session {} and currently working on the final deploy session",
                    sessionNumber);
        } else {
            scheduleBean.setCurrent_session(sessionNumber + 1);
            scheduleBean.setState(ScheduleState.RUNNING);
            LOG.info(
                    "Overridden session {} and currently working on session {}",
                    sessionNumber,
                    currentSession + 1);
        }
        scheduleBean.setState_start_time(System.currentTimeMillis());
        scheduleDAO.update(scheduleBean, scheduleId);
    }
}
