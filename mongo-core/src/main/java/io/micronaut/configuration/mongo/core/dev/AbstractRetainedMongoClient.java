/*
 * Copyright 2017-2026 original authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micronaut.configuration.mongo.core.dev;

import io.micronaut.core.annotation.Internal;

/**
 * What the retained clients of the synchronous, the reactive and the coroutine modules have in common: the driver
 * client they hold, which neither driver shares a type for, and its closing.
 *
 * @param <C> The driver client type
 * @author graemerocher
 * @since 6.3.0
 */
@Internal
public abstract non-sealed class AbstractRetainedMongoClient<C> implements RetainedMongoClient {

    private final C client;
    private final Runnable close;

    /**
     * @param client The driver client
     * @param close Closes the driver client
     */
    protected AbstractRetainedMongoClient(C client, Runnable close) {
        this.client = client;
        this.close = close;
    }

    /**
     * @return The driver client
     */
    public final C client() {
        return client;
    }

    @Override
    public final void close() {
        close.run();
    }
}
