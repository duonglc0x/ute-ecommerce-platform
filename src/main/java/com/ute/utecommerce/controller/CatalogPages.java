package com.ute.utecommerce.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class CatalogPages {
    @GetMapping({"/", "/products", "/products/{id:[0-9]+}"})
    String products() {
        return "catalog";
    }

    @GetMapping("/manage")
    String manage() {
        return "manage";
    }
}
