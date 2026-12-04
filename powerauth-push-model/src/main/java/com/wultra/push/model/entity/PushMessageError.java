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
package com.wultra.push.model.entity;

import com.wultra.push.model.enumeration.MessageErrorSource;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Error describing why a push message failed.
 *
 * @author Lubos Racansky, lubos.racansky@wultra.com
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PushMessageError {

    /**
     * Source of the error.
     */
    private MessageErrorSource source;

    /**
     * Error code.
     */
    private String code;

}
