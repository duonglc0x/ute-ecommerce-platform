package com.ute.utecommerce;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication(exclude = org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration.class)
public class UtecommerceApplication {

	public static void main(String[] args) {
		SpringApplication.run(UtecommerceApplication.class, args);
	}

}
