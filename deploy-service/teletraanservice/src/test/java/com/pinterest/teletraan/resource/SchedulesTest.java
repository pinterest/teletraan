/**
 * Copyright (c) 2026 Pinterest, Inc.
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.pinterest.deployservice.bean.DeployBean;
import com.pinterest.deployservice.bean.DeployState;
import com.pinterest.deployservice.bean.EnvironBean;
import com.pinterest.deployservice.bean.ScheduleBean;
import com.pinterest.deployservice.bean.ScheduleState;
import com.pinterest.deployservice.dao.DeployDAO;
import com.pinterest.deployservice.dao.EnvironDAO;
import com.pinterest.deployservice.dao.ScheduleDAO;
import com.pinterest.teletraan.TeletraanServiceContext;
import com.pinterest.teletraan.universal.security.bean.UserPrincipal;
import java.util.ArrayList;
import javax.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

class SchedulesTest {
    private static final String ENV = "env";
    private static final String STAGE = "prod";

    private EnvironDAO environDAO;
    private ScheduleDAO scheduleDAO;
    private DeployDAO deployDAO;
    private SecurityContext sc;
    private Schedules sut;

    @BeforeEach
    void setUp() {
        environDAO = mock(EnvironDAO.class);
        scheduleDAO = mock(ScheduleDAO.class);
        deployDAO = mock(DeployDAO.class);
        TeletraanServiceContext context = new TeletraanServiceContext();
        context.setEnvironDAO(environDAO);
        context.setScheduleDAO(scheduleDAO);
        context.setDeployDAO(deployDAO);
        sc = mock(SecurityContext.class);
        when(sc.getUserPrincipal()).thenReturn(new UserPrincipal("user", new ArrayList<>()));
        sut = new Schedules(context);
    }

    @Test
    void updateSchedule_attachesNewScheduleWithoutRewritingEnv() throws Exception {
        EnvironBean envBean = new EnvironBean();
        envBean.setDeploy_id("deploy-1");
        when(environDAO.getByStage(ENV, STAGE)).thenReturn(envBean);

        ScheduleBean result = sut.updateSchedule(sc, ENV, STAGE, newScheduleRequest());

        InOrder inOrder = inOrder(scheduleDAO, environDAO);
        inOrder.verify(scheduleDAO).insert(any(ScheduleBean.class));
        inOrder.verify(environDAO).updateScheduleId(ENV, STAGE, result.getId());
        verify(environDAO, never()).update(anyString(), anyString(), any(EnvironBean.class));
    }

    @Test
    void updateSchedule_startsNewScheduleWhenDeployIsAlreadyRunning() throws Exception {
        EnvironBean envBean = new EnvironBean();
        envBean.setDeploy_id("deploy-1");
        when(environDAO.getByStage(ENV, STAGE)).thenReturn(envBean);
        when(deployDAO.getById("deploy-1")).thenReturn(deployIn(DeployState.RUNNING));

        ScheduleBean result = sut.updateSchedule(sc, ENV, STAGE, newScheduleRequest());

        ArgumentCaptor<ScheduleBean> started = ArgumentCaptor.forClass(ScheduleBean.class);
        verify(scheduleDAO).update(started.capture(), eq(result.getId()));
        assertEquals(ScheduleState.RUNNING, started.getValue().getState());
        assertEquals(1, started.getValue().getCurrent_session());
        assertEquals(ScheduleState.RUNNING, result.getState());
    }

    @Test
    void updateSchedule_leavesNewScheduleNotStartedWhenDeployIsDone() throws Exception {
        EnvironBean envBean = new EnvironBean();
        envBean.setDeploy_id("deploy-1");
        when(environDAO.getByStage(ENV, STAGE)).thenReturn(envBean);
        when(deployDAO.getById("deploy-1")).thenReturn(deployIn(DeployState.SUCCEEDED));

        sut.updateSchedule(sc, ENV, STAGE, newScheduleRequest());

        verify(scheduleDAO, never()).update(any(ScheduleBean.class), anyString());
    }

    @Test
    void updateSchedule_updatesExistingScheduleInPlace() throws Exception {
        EnvironBean envBean = new EnvironBean();
        envBean.setSchedule_id("schedule-1");
        when(environDAO.getByStage(ENV, STAGE)).thenReturn(envBean);

        ScheduleBean result = sut.updateSchedule(sc, ENV, STAGE, newScheduleRequest());

        assertEquals("schedule-1", result.getId());
        verify(scheduleDAO).update(any(ScheduleBean.class), eq("schedule-1"));
        verify(scheduleDAO, never()).insert(any(ScheduleBean.class));
        verify(environDAO, never()).updateScheduleId(anyString(), anyString(), anyString());
        verify(environDAO, never()).update(anyString(), anyString(), any(EnvironBean.class));
    }

    private static DeployBean deployIn(DeployState state) {
        DeployBean deploy = new DeployBean();
        deploy.setState(state);
        return deploy;
    }

    private static ScheduleBean newScheduleRequest() {
        ScheduleBean bean = new ScheduleBean();
        bean.setTotal_sessions(2);
        bean.setHost_numbers("1,100");
        bean.setCooldown_times("5,5");
        return bean;
    }
}
