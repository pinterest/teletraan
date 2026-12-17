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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.pinterest.deployservice.bean.AgentBean;
import com.pinterest.deployservice.bean.AgentState;
import com.pinterest.deployservice.bean.DeployBean;
import com.pinterest.deployservice.bean.EnvironBean;
import com.pinterest.deployservice.dao.AgentDAO;
import com.pinterest.deployservice.dao.DeployDAO;
import com.pinterest.deployservice.dao.EnvironDAO;
import com.pinterest.teletraan.TeletraanServiceContext;
import javax.ws.rs.BadRequestException;
import javax.ws.rs.core.SecurityContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

class EnvAgentsTest {
    private static final String ENV_NAME = "service";
    private static final String STAGE_NAME = "prod";
    private static final String ENV_ID = "service-prod";
    private static final String HOST_ID = "host-1";

    private final AgentDAO agentDAO = mock(AgentDAO.class);
    private final DeployDAO deployDAO = mock(DeployDAO.class);
    private final SecurityContext securityContext = mock(SecurityContext.class);
    private EnvAgents envAgents;

    @BeforeEach
    void setUp() throws Exception {
        EnvironDAO environDAO = mock(EnvironDAO.class);
        EnvironBean env = new EnvironBean();
        env.setEnv_id(ENV_ID);
        when(environDAO.getByStage(ENV_NAME, STAGE_NAME)).thenReturn(env);
        when(securityContext.getUserPrincipal()).thenReturn(() -> "operator");

        TeletraanServiceContext context = new TeletraanServiceContext();
        context.setAgentDAO(agentDAO);
        context.setDeployDAO(deployDAO);
        context.setEnvironDAO(environDAO);
        envAgents = new EnvAgents(context);
    }

    @ParameterizedTest
    @EnumSource(
            value = AgentState.class,
            names = {"RESET", "PAUSED_BY_USER", "NORMAL"})
    void updatesStateWithoutLookingUpADeploy(AgentState state) throws Exception {
        AgentBean body = new AgentBean();
        body.setState(state);

        envAgents.update(securityContext, ENV_NAME, STAGE_NAME, HOST_ID, body);

        ArgumentCaptor<AgentBean> update = ArgumentCaptor.forClass(AgentBean.class);
        verify(agentDAO).update(eq(HOST_ID), eq(ENV_ID), update.capture());
        assertEquals(state, update.getValue().getState());
        verifyNoInteractions(deployDAO);
    }

    @Test
    void storesTheCanonicalIdOfADeployInTheRequestedStage() throws Exception {
        DeployBean deploy = new DeployBean();
        deploy.setDeploy_id("Deploy-1");
        deploy.setEnv_id(ENV_ID);
        when(deployDAO.getById("deploy-1")).thenReturn(deploy);
        AgentBean body = new AgentBean();
        body.setDeploy_id("deploy-1");

        envAgents.update(securityContext, ENV_NAME, STAGE_NAME, HOST_ID, body);

        ArgumentCaptor<AgentBean> update = ArgumentCaptor.forClass(AgentBean.class);
        verify(agentDAO).update(eq(HOST_ID), eq(ENV_ID), update.capture());
        assertEquals("Deploy-1", update.getValue().getDeploy_id());
    }

    @ParameterizedTest
    @ValueSource(strings = {"staging-deploy", "unknown-deploy", ""})
    void rejectsInvalidDeploysForTheRequestedStage(String deployId) throws Exception {
        DeployBean stagingDeploy = new DeployBean();
        stagingDeploy.setDeploy_id("staging-deploy");
        stagingDeploy.setEnv_id("service-staging");
        when(deployDAO.getById("staging-deploy")).thenReturn(stagingDeploy);
        AgentBean body = new AgentBean();
        body.setDeploy_id(deployId);

        assertThrows(
                BadRequestException.class,
                () -> envAgents.update(securityContext, ENV_NAME, STAGE_NAME, HOST_ID, body));

        verifyNoInteractions(agentDAO);
    }

    @Test
    void requiresAnUpdateBody() {
        assertThrows(
                BadRequestException.class,
                () -> envAgents.update(securityContext, ENV_NAME, STAGE_NAME, HOST_ID, null));

        verifyNoInteractions(agentDAO, deployDAO);
    }
}
