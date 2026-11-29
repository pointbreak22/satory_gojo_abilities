package com.pointbreak22.triorb;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Защита мира от ошибок плагина: исключение в системе плагина роняет весь мир, поэтому каждое
 * действие плагина выполняется через run(), а ошибка только пишется в лог (по одному разу на место).
 */
final class Safe {

    private static final Logger _LOG = Logger.getLogger("TriOrbPhysics");
    private static final Set<String> _reported = ConcurrentHashMap.newKeySet();

    private Safe() {
    }

    static void run(String where, Runnable action) {
        try {
            action.run();
        } catch (Throwable t) {
            if (_reported.add(where + ":" + t.getClass().getName()))
                _LOG.log(Level.WARNING, "TriOrb: error in " + where + " (effect skipped, world keeps running)", t);
        }
    }
}
