package com.ute.utecommerce;

import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.service.TaxonomyService;
import jakarta.persistence.EntityManager;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@WithMockUser(roles="ADMIN")
class TaxonomyApiTests {
    private static final String CATEGORIES = "/api/admin/categories";
    private static final String BRANDS = "/api/admin/brands";
    private static final String ATTRIBUTES = "/api/admin/attributes";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired TaxonomyService taxonomy;
    @Autowired EntityManager em;

    private ResultActions send(MockHttpServletRequestBuilder request, Object data) throws Exception {
        return mvc.perform(request.contentType("application/json").content(json.writeValueAsBytes(data)));
    }

    private long create(String path, Object data) throws Exception {
        byte[] result = send(post(path), data).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        return json.readTree(result).get("id").asLong();
    }

    @Test
    void administrationRequiresAdmin() throws Exception {
        mvc.perform(get("/api/admin/catalog/options").with(anonymous())).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/catalog/options").with(user("seller").roles("SELLER")))
                .andExpect(status().isForbidden());
        send(post(CATEGORIES).with(user("seller").roles("SELLER")), Map.of("name","A","slug","a"))
                .andExpect(status().isForbidden());
    }

    @Test
    void visibilityFollowsWholeTreeAndCyclesAreRejected() throws Exception {
        long root = create(CATEGORIES, Map.of("name","Thời trang","slug","thoi-trang"));
        long child = create(CATEGORIES, Map.of("name","Áo","slug","ao","parentId",root));
        long leaf = create(CATEGORIES, Map.of("name","Áo dài","slug","ao-dai","parentId",child));
        em.clear();
        assertThat(taxonomy.activeCategoryIds(root)).containsExactlyInAnyOrder(root, child, leaf);
        assertThat(taxonomy.activeCategoryIds(child)).containsExactlyInAnyOrder(child, leaf);

        send(put(CATEGORIES + "/" + root), Map.of("name","A","slug","a","status","INACTIVE"))
                .andExpect(status().isOk());
        assertThat(taxonomy.activeCategoryIds(child)).isEmpty();
        mvc.perform(get("/api/catalog/options").with(user("buyer")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories").isEmpty());
        mvc.perform(get("/api/admin/catalog/options"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categories.length()").value(3));
        em.clear();
        send(put(CATEGORIES + "/" + root), Map.of("name","A","slug","a","parentId",leaf))
                .andExpect(status().isBadRequest());
        send(put(CATEGORIES + "/" + child), Map.of("name","B","slug","b","parentId",child))
                .andExpect(status().isBadRequest());
        mvc.perform(delete(CATEGORIES + "/" + root)).andExpect(status().isConflict());
    }

    @Test
    void brandAndCategoryCanBeEditedAndDeletedWhenUnused() throws Exception {
        for (String path : new String[]{CATEGORIES, BRANDS}) {
            long id = create(path, Map.of("name","  Thử nghiệm  ","slug","thu-nghiem"));
            send(put(path + "/" + id), Map.of("name","  Mới  ","slug","moi","status","INACTIVE",
                    "imageUrl","https://img.example.com/test.png"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Mới"))
                    .andExpect(jsonPath("$.imageUrl").value("https://img.example.com/test.png"));
            send(post(path), Map.of("name","Trùng","slug","moi")).andExpect(status().isConflict());
            send(post(path), Map.of("name","A","slug","a_b")).andExpect(status().isBadRequest());
            send(post(path), Map.of("name","A","slug","a","imageUrl","javascript:alert(1)"))
                    .andExpect(status().isBadRequest());
            send(post(path), Map.of("name","A","slug","a","status","OTHER"))
                    .andExpect(status().isBadRequest());
            mvc.perform(delete(path + "/" + id)).andExpect(status().isNoContent());
            em.flush();
            mvc.perform(delete(path + "/" + id)).andExpect(status().isNotFound());
        }
    }

    @Test
    void productReferencesBlockDeletion() throws Exception {
        long category = create(CATEGORIES, Map.of("name","Điện tử","slug","dien-tu"));
        long brand = create(BRANDS, Map.of("name","UTE","slug","ute"));
        User owner = new User();
        owner.setEmail("taxonomy@example.org");
        owner.setPasswordHash("test");
        owner.setFullName("Seller");
        em.persist(owner);
        Shop shop = new Shop();
        shop.setName("Shop");
        shop.setSlug("test-shop");
        shop.setOwner(owner);
        em.persist(shop);
        Product product = new Product();
        product.setName("Máy ảnh");
        product.setSlug("may-anh");
        product.setCategory(em.getReference(Category.class, category));
        product.setBrand(em.getReference(Brand.class, brand));
        product.setShop(shop);
        em.persist(product);
        em.clear();
        mvc.perform(delete(CATEGORIES + "/" + category)).andExpect(status().isConflict());
        mvc.perform(delete(BRANDS + "/" + brand)).andExpect(status().isConflict());
    }

    @Test
    void attributeCodesAndValuesAreUniqueAndAvailableAsOptions() throws Exception {
        long id = create(ATTRIBUTES, Map.of("name","Màu","code","color"));
        String values = ATTRIBUTES + "/" + id + "/values";
        long value = create(values, Map.of("value","Đỏ"));
        mvc.perform(get("/api/catalog/options").with(user("buyer")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.attributes[0].code").value("COLOR"))
                .andExpect(jsonPath("$.attributes[0].values[0].id").value(value))
                .andExpect(jsonPath("$.attributes[0].values[0].value").value("Đỏ"));
        send(post(ATTRIBUTES), Map.of("name","Khác","code","COLOR")).andExpect(status().isConflict());
        send(post(values), Map.of("value"," Đỏ ")).andExpect(status().isConflict());
        send(post(values), Map.of("value","   ")).andExpect(status().isBadRequest());
    }
}
