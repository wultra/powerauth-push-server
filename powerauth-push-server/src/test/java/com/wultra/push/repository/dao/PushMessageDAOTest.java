/*
 * Copyright 2026 Wultra s.r.o.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.wultra.push.repository.dao;

import com.wultra.push.model.entity.PushMessage;
import com.wultra.push.model.entity.PushMessageBody;
import com.wultra.push.repository.model.PushMessageEntity;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Test for {@link PushMessageDAO}.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql
@Transactional
class PushMessageDAOTest {

    private static final long DEVICE_ID = 2001L;

    @Autowired
    private PushMessageDAO tested;

    @Autowired
    private EntityManager entityManager;

    @Test
    void testStorePushMessageObject_externalMessageId() throws Exception {
        final Long id = tested.storePushMessageObject(message("msg-001"), DEVICE_ID).getId();
        entityManager.flush();

        assertEquals("msg-001", loadExternalMessageId(id));
    }

    @Test
    void testStorePushMessageObject_withoutExternalMessageId() throws Exception {
        final Long id = tested.storePushMessageObject(message(null), DEVICE_ID).getId();
        entityManager.flush();

        assertNull(loadExternalMessageId(id));
    }

    @Test
    void testStorePushMessageObject_nullAttributes() throws Exception {
        final PushMessage message = message(null);
        message.setAttributes(null);

        final PushMessageEntity entity = tested.storePushMessageObject(message, DEVICE_ID);

        assertEquals(Boolean.FALSE, entity.getPersonal());
        assertEquals(Boolean.FALSE, entity.getSilent());
    }

    private String loadExternalMessageId(final Long id) {
        return (String) entityManager.createNativeQuery("select external_message_id from push_message where id=:id")
                .setParameter("id", id)
                .getSingleResult();
    }

    private static PushMessage message(final String externalMessageId) {
        final PushMessageBody body = new PushMessageBody();
        body.setTitle("title");
        body.setBody("body");
        final PushMessage message = new PushMessage();
        message.setExternalMessageId(externalMessageId);
        message.setUserId("user");
        message.setBody(body);
        return message;
    }
}
