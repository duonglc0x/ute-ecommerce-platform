package com.ute.utecommerce.controller;

import com.ute.utecommerce.dto.Taxonomy.*;
import com.ute.utecommerce.service.TaxonomyService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TaxonomyController {
    private final TaxonomyService taxonomy;

    @GetMapping("/catalog/options")
    Options options() {
        return taxonomy.options(false);
    }

    @GetMapping("/admin/catalog/options")
    Options adminOptions() {
        return taxonomy.options(true);
    }

    @PostMapping("/admin/categories")
    CategoryOption createCategory(@Valid @RequestBody EntryInput input) {
        return taxonomy.saveCategory(null, input);
    }

    @PutMapping("/admin/categories/{id}")
    CategoryOption updateCategory(@PathVariable Long id, @Valid @RequestBody EntryInput input) {
        return taxonomy.saveCategory(id, input);
    }

    @DeleteMapping("/admin/categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteCategory(@PathVariable Long id) {
        taxonomy.deleteCategory(id);
    }

    @PostMapping("/admin/brands")
    BrandOption createBrand(@Valid @RequestBody EntryInput input) {
        return taxonomy.saveBrand(null, input);
    }

    @PutMapping("/admin/brands/{id}")
    BrandOption updateBrand(@PathVariable Long id, @Valid @RequestBody EntryInput input) {
        return taxonomy.saveBrand(id, input);
    }

    @DeleteMapping("/admin/brands/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteBrand(@PathVariable Long id) {
        taxonomy.deleteBrand(id);
    }

    @PostMapping("/admin/attributes")
    AttributeOption createAttribute(@Valid @RequestBody AttributeInput input) {
        return taxonomy.createAttribute(input);
    }

    @PostMapping("/admin/attributes/{id}/values")
    ValueOption createValue(@PathVariable Long id, @Valid @RequestBody ValueInput input) {
        return taxonomy.createValue(id, input);
    }
}
