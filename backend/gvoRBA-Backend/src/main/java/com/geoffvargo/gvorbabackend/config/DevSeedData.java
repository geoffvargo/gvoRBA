package com.geoffvargo.gvorbabackend.config;

import com.geoffvargo.gvorbabackend.models.*;
import com.geoffvargo.gvorbabackend.models.Role;
import com.geoffvargo.gvorbabackend.repos.*;

import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.*;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.*;
import org.springframework.security.crypto.password.*;

import java.util.*;

/**
 * Seeds the {@code user1} and {@code admin} demo accounts (password {@code password1}).
 * Only active under the {@code dev} profile, so production never gets them.
 */
@Configuration
@Profile("dev")
public class DevSeedData {
	/**
	 * Creates {@code user1} (member) and {@code admin} if they don't exist.
	 * Runs after {@link BaseSeedData#seedRolesAndRooms}, which creates the roles.
	 */
	@Bean
	@Order(2)
	CommandLineRunner seedDemoAccounts(UserRepository userRepository, RoleRepository roleRepository,
	                                   PasswordEncoder passwordEncoder,
	                                   @Value("${app.seed.password}") String seedPassword) {
		return args -> {
			Role userRole = BaseSeedData.ensureRole(roleRepository, AppRole.ROLE_USER);
			Role adminRole = BaseSeedData.ensureRole(roleRepository, AppRole.ROLE_ADMIN);
			
			createIfMissing(userRepository, passwordEncoder, "user1", "user1@blah.com", userRole, seedPassword);
			createIfMissing(userRepository, passwordEncoder, "admin", "admin@blah.com", adminRole, seedPassword);
		};
	}
	
	private void createIfMissing(UserRepository userRepository, PasswordEncoder passwordEncoder, String name,
	                             String email, Role role, String password) {
		if (userRepository.existsByName(name)) {
			return;
		}
		
		User user = User.builder()
			            .name(name)
			            .email(email)
			            .password(passwordEncoder.encode(password))
			            .role(role)
			            .createdOn(new Date())
			            .enabled(true)
			            .build().withDefaultPrefs();
		
		userRepository.save(user);
	}
}
