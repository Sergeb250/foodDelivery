package com.fooddelivery.customer.config;

import com.fooddelivery.customer.model.Customer;
import com.fooddelivery.customer.model.Role;
import com.fooddelivery.customer.repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inserts the demo accounts on an empty customer_db. Order matters: restaurant-service seeds restaurants owned by
 * ids 4 (bob) and 5 (carol), so these ids must line up.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.seed.enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {

    private final CustomerRepository customerRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.seed.default-password}")
    private String defaultPassword;

    @Override
    @Transactional
    public void run(String... args) {
        if (customerRepository.count() > 0) {
            return;
        }
        String encoded = passwordEncoder.encode(defaultPassword);
        user("admin", "Ama", "Admin", "+233200000001", null, "Accra", Role.ADMIN, encoded);
        user("alice", "Alice", "Mensah", "+233200000002", "12 Oxford Street, Osu", "Accra", Role.CUSTOMER, encoded);
        user("kofi", "Kofi", "Boateng", "+233200000003", "7 Prempeh II Street, Adum", "Kumasi", Role.CUSTOMER, encoded);
        user("bob", "Bob", "Owusu", "+233200000004", null, "Accra", Role.RESTAURANT_OWNER, encoded);
        user("carol", "Carol", "Asante", "+233200000005", null, "Kumasi", Role.RESTAURANT_OWNER, encoded);
        user("dave", "Dave", "Tetteh", "+233200000006", null, "Accra", Role.DRIVER, encoded);
        user("erin", "Erin", "Addo", "+233200000007", null, "Accra", Role.DRIVER, encoded);
        log.info("Seeded demo data: {} accounts", customerRepository.count());
    }

    private void user(String username, String firstName, String lastName, String phone, String address,
                      String city, Role role, String encodedPassword) {
        customerRepository.save(Customer.builder()
                .username(username)
                .email(username + "@fooddelivery.test")
                .password(encodedPassword)
                .firstName(firstName)
                .lastName(lastName)
                .phone(phone)
                .deliveryAddress(address)
                .city(city)
                .role(role)
                .build());
    }
}
