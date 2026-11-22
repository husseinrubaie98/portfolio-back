package com.husseinrubaie.portfolio_back.rest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController("/about")
public class AboutController {

    @GetMapping("/")
    public static String getAbout() {
        return "Hello, I am Hussein Rubaie, a passionate software developer with expertise in Java and Spring Boot. I love creating innovative solutions and contributing to open-source projects.";
    }
}
