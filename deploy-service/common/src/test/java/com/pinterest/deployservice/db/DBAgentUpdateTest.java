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
package com.pinterest.deployservice.db;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.pinterest.deployservice.bean.AgentBean;
import com.pinterest.deployservice.bean.AgentState;
import java.sql.Connection;
import java.sql.ParameterMetaData;
import java.sql.PreparedStatement;
import org.apache.commons.dbcp.BasicDataSource;
import org.junit.jupiter.api.Test;

class DBAgentUpdateTest {
    @Test
    void scopedUpdateKeepsIdentityOutOfSetClause() throws Exception {
        BasicDataSource dataSource = mock(BasicDataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        ParameterMetaData parameterMetaData = mock(ParameterMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("UPDATE agents SET state=? WHERE host_id=? AND env_id=?"))
                .thenReturn(statement);
        when(statement.getParameterMetaData()).thenReturn(parameterMetaData);
        when(parameterMetaData.getParameterCount()).thenReturn(3);

        AgentBean agent = new AgentBean();
        agent.setHost_id("host-1");
        agent.setHost_name("host-one");
        agent.setEnv_id("env-1");
        agent.setState(AgentState.RESET);

        new DBAgentDAOImpl(dataSource).update("host-1", "env-1", agent);

        verify(connection)
                .prepareStatement("UPDATE agents SET state=? WHERE host_id=? AND env_id=?");
        verify(statement).setObject(1, "RESET");
        verify(statement).setObject(2, "host-1");
        verify(statement).setObject(3, "env-1");
        verify(statement).executeUpdate();
    }

    @Test
    void identityOnlyUpdateDoesNotOpenConnection() throws Exception {
        BasicDataSource dataSource = mock(BasicDataSource.class);
        AgentBean agent = new AgentBean();
        agent.setHost_id("host-1");
        agent.setHost_name("host-one");
        agent.setEnv_id("env-1");

        new DBAgentDAOImpl(dataSource).update("host-1", "env-1", agent);

        verifyNoInteractions(dataSource);
    }
}
