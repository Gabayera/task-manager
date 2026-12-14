package com.taskmanager.service;

import com.taskmanager.domain.Category;
import com.taskmanager.exception.ValidationException;
import com.taskmanager.persistence.CategoryRepository;

import java.util.List;

public class CategoryService {
    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public List<Category> getCategories(String userId) {
        return categoryRepository.findAllByUserId(userId);
    }

    public Category createCategory(String userId, String name, String color) {
        if (name == null || name.isBlank()) {
            throw new ValidationException("Name cannot be empty");
        }

        List<Category> existingCategories = categoryRepository.findAllByUserId(userId);
        for (Category c : existingCategories) {
            if (c.getName().equalsIgnoreCase(name.trim())) {
                throw new ValidationException("Category name already exists");
            }
        }

        String id = categoryRepository.nextId(); // unique across users, never reused
        Category category = new Category(id, userId, name, color);
        categoryRepository.save(category);
        return category;
    }

    /**
     * Renames a category owned by {@code userId}. A category that exists but
     * belongs to another user is reported like a missing one.
     *
     * @param userId     id of the logged-in user
     * @param categoryId id of the category to rename
     * @param newName    the new name (must not be blank, must be unique per user)
     * @throws ValidationException if the name is blank/duplicate, or the
     *                             category is not owned by {@code userId}
     */
    public void renameCategory(String userId, String categoryId, String newName) {
        if (newName == null || newName.isBlank()) {
            throw new ValidationException("Name cannot be empty");
        }
        if (userId == null || userId.isBlank()) {
            throw new ValidationException("userId", "userId must not be blank");
        }

        List<Category> categories = categoryRepository.findAllByUserId(userId);
        Category target = categories.stream()
                .filter(c -> c.getId().equals(categoryId))
                .findFirst()
                .orElseThrow(() -> new ValidationException("Category not found"));

        for (Category c : categories) {
            if (!c.getId().equals(categoryId) && c.getName().equalsIgnoreCase(newName.trim())) {
                throw new ValidationException("Category name already exists");
            }
        }

        Category updated = new Category(target.getId(), target.getUserId(), newName, target.getColor());
        categoryRepository.save(updated);
    }

    /**
     * Deletes a category owned by {@code userId}.
     *
     * @param userId     id of the logged-in user
     * @param categoryId id of the category to delete
     * @throws ValidationException if the category is not owned by {@code userId}
     */
    public void deleteCategory(String userId, String categoryId) {
        if (userId == null || userId.isBlank()) {
            throw new ValidationException("userId", "userId must not be blank");
        }

        Category target = categoryRepository.findAllByUserId(userId).stream()
                .filter(c -> c.getId().equals(categoryId))
                .findFirst()
                .orElseThrow(() -> new ValidationException("Category not found"));

        categoryRepository.delete(target.getId());
    }
}