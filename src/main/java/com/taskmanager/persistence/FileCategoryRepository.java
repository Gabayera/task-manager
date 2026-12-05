package com.taskmanager.persistence;

import com.taskmanager.domain.Category;
import com.taskmanager.exception.StorageException;
import com.taskmanager.util.FileStorage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class FileCategoryRepository implements CategoryRepository {
    private final Path path;
    private static final String COLUMNS = "id|userId|name|color";

    private final List<Category> categories = new ArrayList<>();
    private IdCounter idCounter;

    public FileCategoryRepository(Path path) {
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
                    if (parts.length != 4) {
                        DataFile.warnSkipped(path, record, "expected 4 fields, found " + parts.length);
                        continue;
                    }
                    categories.add(new Category(
                            FileStorage.unescape(parts[0]),
                            FileStorage.unescape(parts[1]),
                            FileStorage.unescape(parts[2]),
                            FileStorage.unescape(parts[3])));
                } catch (Exception e) {
                    DataFile.warnSkipped(path, record, e.getMessage());
                }
            }
            idCounter = new IdCounter("C", content.nextId(), categories.stream().map(Category::getId).toList());
        } catch (IOException e) {
            throw new StorageException("Failed to load categories", e);
        }
    }

    private void saveToFile() {
        List<String> lines = new ArrayList<>();
        for (Category c : categories) {
            lines.add(String.join("|",
                    FileStorage.escape(c.getId()),
                    FileStorage.escape(c.getUserId()),
                    FileStorage.escape(c.getName()),
                    FileStorage.escape(c.getColor())));
        }
        try {
            DataFile.write(path, idCounter.peek(), COLUMNS, lines);
        } catch (IOException e) {
            throw new StorageException("Failed to save categories", e);
        }
    }

    @Override
    public List<Category> findAll() {
        return new ArrayList<>(categories);
    }

    @Override
    public List<Category> findAllByUserId(String userId) {
        return categories.stream().filter(c -> c.getUserId().equals(userId)).collect(Collectors.toList());
    }

    @Override
    public void save(Category category) {
        categories.removeIf(c -> c.getId().equals(category.getId()));
        categories.add(category);
        saveToFile();
    }

    @Override
    public void delete(Category category) {
        delete(category.getId());
    }

    @Override
    public void delete(String id) {
        categories.removeIf(c -> c.getId().equals(id));
        saveToFile();
    }

    @Override
    public String nextId() {
        return idCounter.next();
    }
}
