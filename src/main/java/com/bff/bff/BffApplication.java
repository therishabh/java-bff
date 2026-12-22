package com.bff.bff;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the BFF. Run this class (or ./mvnw spring-boot:run) to start the server.
 *
 * @SpringBootApplication      starts Spring Boot and scans this package for controllers, services, filters.
 * @ConfigurationPropertiesScan registers every *Properties record (GatewayRoutesProperties)
 *                              so application.properties values are bound to them automatically.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class BffApplication {

	public static void main(String[] args) {
		SpringApplication.run(BffApplication.class, args);
	}

}
