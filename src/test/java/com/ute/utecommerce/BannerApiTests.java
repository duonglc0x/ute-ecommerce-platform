package com.ute.utecommerce;

import com.ute.utecommerce.service.MediaService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@TestPropertySource(properties="spring.datasource.url=jdbc:h2:mem:banners;MODE=MySQL;NON_KEYWORDS=VALUE,KEY")
class BannerApiTests extends WorkflowFixture {
    @MockitoBean MediaService media;
    private static final String PATH = "/api/admin/banners";
    private static final String IMAGE = "https://example.org/banner.jpg";

    @Test
    void uploadScheduleEditVisibilityAndFallback() throws Exception {
        when(media.banner(any(), isNull())).thenReturn(new MediaService.Asset(IMAGE, "test-image"));
        fetch(manager, PATH).andExpect(status().isForbidden());
        mvc.perform(multipart(PATH).file("image", new byte[]{1}).header("Authorization",bearer(admin))
                .param("title","Banner").param("sortOrder","0").param("active","true").param("targetUrl","//example.org"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(media);
        var response = mvc.perform(multipart(PATH).file("image", new byte[]{1}).header("Authorization",bearer(admin))
                .param("title","Banner").param("sortOrder","1").param("active","true")
                .param("startAt","2099-01-01T00:00").param("targetUrl","/promotions"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imagePublicId").doesNotExist()).andReturn();
        long id = json.readTree(response.getResponse().getContentAsByteArray()).get("id").asLong();
        mvc.perform(get("/")).andExpect(content().string(not(containsString(IMAGE))));
        mvc.perform(multipart(HttpMethod.PUT,PATH+"/"+id).header("Authorization",bearer(admin))
                .param("title","Ưu đãi").param("sortOrder","0").param("active","true").param("targetUrl","/products"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrl").value(IMAGE));
        mvc.perform(get("/")).andExpect(content().string(containsString(IMAGE)))
                .andExpect(content().string(not(containsString("class=\"store-hero\""))));
        mvc.perform(patch(PATH+"/"+id+"/status").contentType("application/json").content("{\"active\":false}")
                .header("Authorization",bearer(admin))).andExpect(status().isOk());
        mvc.perform(get("/")).andExpect(content().string(not(containsString(IMAGE))))
                .andExpect(content().string(containsString("class=\"store-hero\"")));
    }
}
