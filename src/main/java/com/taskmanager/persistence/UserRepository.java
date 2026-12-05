package com.taskmanager.persistence;

import com.taskmanager.domain.User;

import java.util.List;
import java.util.Optional;

public interface UserRepository {
    List<User> findAll();

    Optional<User> findByUsername(String username);

    void save(User user);

    /**
     * Returns a new, never used id and advances the persistent id counter
     * (stored in the file header on the next save; Rule 6.3.4).
     *
     * @return the new id
     */
    String nextId();
}