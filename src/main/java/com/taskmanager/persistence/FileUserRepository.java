package com.taskmanager.persistence;

import com.taskmanager.domain.User;
import com.taskmanager.exception.StorageException;
import com.taskmanager.util.FileStorage;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class FileUserRepository implements UserRepository {
    private final Path path;
    private static final String COLUMNS = "id|username|passwordHash|salt|createdAt";

    private final List<User> users = new ArrayList<>();
    private IdCounter idCounter;

    public FileUserRepository(Path path) {
        this.path = path;
        load();
    }

    private void load() {
        try {
            DataFile.Content content = DataFile.read(path);
            for (DataFile.Line record : content.records()) {
                String line = record.text();
                try {
                    String[] parts = line.split("\\|", -1);
                    if (parts.length != 5) {
                        DataFile.warnSkipped(path, record, "expected 5 fields, found " + parts.length);
                        continue;
                    }
                    users.add(new User(
                            FileStorage.unescape(parts[0]),
                            FileStorage.unescape(parts[1]),
                            FileStorage.unescape(parts[2]),
                            FileStorage.unescape(parts[3]),
                            LocalDateTime.parse(parts[4])
                    ));
                } catch (Exception e) {
                    DataFile.warnSkipped(path, record, e.getMessage());
                }
            }
            idCounter = new IdCounter("U", content.nextId(), users.stream().map(User::getId).toList());
        } catch (IOException e) {
            throw new StorageException("Failed to load users", e);
        }
    }

    private void saveToFile() {
        List<String> lines = new ArrayList<>();
        for (User u : users) {
            lines.add(String.join("|",
                    FileStorage.escape(u.getId()),
                    FileStorage.escape(u.getUsername()),
                    FileStorage.escape(u.getPasswordHash()),
                    FileStorage.escape(u.getSalt()),
                    u.getCreatedAt().toString()
            ));
        }
        try {
            DataFile.write(path, idCounter.peek(), COLUMNS, lines);
        } catch (IOException e) {
            throw new StorageException("Failed to save users", e);
        }
    }

    @Override
    public List<User> findAll() {
        return new ArrayList<>(users);
    }

    @Override
    public Optional<User> findByUsername(String username) {
        return users.stream().filter(u -> u.getUsername().equals(username)).findFirst();
    }

    @Override
    public void save(User user) {
        users.removeIf(u -> u.getId().equals(user.getId()) || u.getUsername().equals(user.getUsername()));
        users.add(user);
        saveToFile();
    }

    @Override
    public String nextId() {
        return idCounter.next();
    }
}
