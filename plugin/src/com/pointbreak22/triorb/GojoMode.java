package com.pointbreak22.triorb;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Включены ли у игрока способности Годжо (команда /satoru). По умолчанию включены; список игроков,
 * которые их выключили, хранится в файле данных плагина и переживает перезапуск.
 */
final class GojoMode {

    private static final Set<UUID> _disabled = ConcurrentHashMap.newKeySet();
    private static Path _file;

    private GojoMode() {
    }

    static void init(Path dataDirectory) {
        Safe.run("GojoMode.init", () -> {
            try {
                _file = dataDirectory.resolve("satoru_disabled.txt");
                if (Files.exists(_file))
                    for (String line : Files.readAllLines(_file, StandardCharsets.UTF_8))
                        if (!line.isBlank()) _disabled.add(UUID.fromString(line.trim()));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    static boolean isEnabled(UUID player) {
        return player == null || !_disabled.contains(player);
    }

    /** Переключает и возвращает новое состояние (true — включены). */
    static boolean toggle(UUID player) {
        boolean nowEnabled;
        if (_disabled.remove(player)) nowEnabled = true;
        else {
            _disabled.add(player);
            nowEnabled = false;
        }
        _Save();
        return nowEnabled;
    }

    private static void _Save() {
        if (_file == null) return;
        Safe.run("GojoMode.save", () -> {
            StringBuilder sb = new StringBuilder();
            for (UUID id : _disabled) sb.append(id).append('\n');
            try {
                Files.createDirectories(_file.getParent());
                Files.writeString(_file, sb.toString(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }
}
