/*
 * Copyright 2002-2008 Peter Lin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *   http://jamocha.sourceforge.net/
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 */
package org.morendo.gui;

import org.morendo.messagerouter.MessageRouter;
import org.morendo.messagerouter.StringChannel;
import org.morendo.rete.Rete;

import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.SwingUtilities;

/** Runs the commands of the GUI's buttons and menus. */
public final class EngineCommands {

    private EngineCommands() {}

    /**
     * Reads something from the engine on the router thread, once the command it is busy with has
     * ended, and shows it on the event thread. Read from the event thread, a collection could
     * change under the reader while rules ran (ConcurrentModificationException).
     */
    public static <T> void read(Rete engine, Function<Rete, T> reader, Consumer<T> show) {
        engine.getMessageRouter()
                .execute(
                        () -> {
                            T value = reader.apply(engine);
                            SwingUtilities.invokeLater(() -> show.accept(value));
                        });
    }

    /**
     * Runs a command on the engine's router thread, which owns the engine, and then the given step,
     * to show the result, on the event thread. Returns at once: the event thread does not wait for
     * the engine, which may be busy for as long as a rule runs.
     */
    public static void run(Rete engine, String command, Runnable then) {
        Thread waiter =
                new Thread(
                        () -> {
                            MessageRouter router = engine.getMessageRouter();
                            StringChannel channel = router.openChannel("gui_command");
                            try {
                                // the events are shown by the log tab
                                channel.executeCommand(command, event -> {});
                            } finally {
                                router.closeChannel(channel);
                            }
                            SwingUtilities.invokeLater(then);
                        },
                        "gui-command");
        waiter.setDaemon(true);
        waiter.start();
    }
}
