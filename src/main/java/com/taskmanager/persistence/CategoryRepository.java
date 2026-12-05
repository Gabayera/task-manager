package com.taskmanager.persistence;

import com.taskmanager.domain.Category;

import java.util.List;

public interface CategoryRepository {
    List<Category> findAllByUserId(String userId);

    List<Category> findAll();

    void save(Category category);

    void delete(Category category);

    void delete(String id);

    /**
     * Returns a new, never used id and advances the persistent id counter
     * (stored in the file header on the next save; Rule 6.3.4).
     *
     * @return the new id
     */
    String nextId();
}