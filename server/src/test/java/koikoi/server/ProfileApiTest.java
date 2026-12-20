package koikoi.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.ResultActions;

/** 個人檔案（PRF）：編輯、頭貼與公開頁。 */
class ProfileApiTest extends ApiTestSupport {
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 1, 2, 3};

    @Autowired
    JdbcClient jdbc;

    @Test
    void editProfileAndPublishIt() throws Exception {
        Browser b = login("z11395001@yuntech.edu.tw", "王小明");
        String id = json(b.get("/api/session")
                .andExpect(jsonPath("$.user.avatarId").value(nullValue()))
                .andExpect(jsonPath("$.user.bio").value(""))
                .andExpect(jsonPath("$.user.publicProfile").value(false)), "$.user.id");
        mvc.perform(get("/api/users/" + id)).andExpect(status().isNotFound());

        b.perform(put("/api/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"王小明\",\"bio\":\"" + "字".repeat(151) + "\",\"publicProfile\":true}"))
                .andExpect(status().is(422))
                .andExpect(jsonPath("$.detail").value("自我介紹 150 字以內"));
        b.perform(put("/api/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\" 小明 \",\"bio\":\"吉他社\",\"publicProfile\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("小明"))
                .andExpect(jsonPath("$.bio").value("吉他社"))
                .andExpect(jsonPath("$.publicProfile").value(true));

        avatar(b, MediaType.IMAGE_PNG, "<svg/>".getBytes(StandardCharsets.UTF_8)).andExpect(status().is(422));
        String avatarId = json(avatar(b, MediaType.IMAGE_JPEG, JPEG).andExpect(status().isOk()), "$.avatarId");
        mvc.perform(get("/api/images/" + avatarId)).andExpect(content().bytes(JPEG));

        // 不用登入；不給學號與缺席
        mvc.perform(get("/api/users/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("小明"))
                .andExpect(jsonPath("$.bio").value("吉他社"))
                .andExpect(jsonPath("$.avatarId").value(avatarId))
                .andExpect(jsonPath("$.totalCount").value(0))
                .andExpect(jsonPath("$.studentId").doesNotExist())
                .andExpect(jsonPath("$.absent").doesNotExist());

        b.perform(delete("/api/me/avatar")).andExpect(jsonPath("$.avatarId").value(nullValue()));
        b.perform(put("/api/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"小明\",\"bio\":\"\",\"publicProfile\":false}")).andExpect(status().isOk());
        mvc.perform(get("/api/users/" + id)).andExpect(status().isNotFound());
    }

    @Test
    void replacedAvatarIsCleanedUpLaterButCurrentOneIsKept() throws Exception {
        Browser b = login("z11395002@yuntech.edu.tw", "陳小華");
        String first = json(avatar(b, MediaType.IMAGE_JPEG, JPEG), "$.avatarId");
        age(first);
        String second = json(avatar(b, MediaType.IMAGE_JPEG, JPEG).andExpect(status().isOk()), "$.avatarId");
        assertThat(exists(first)).isTrue();

        age(second);
        String third = json(avatar(b, MediaType.IMAGE_JPEG, JPEG).andExpect(status().isOk()), "$.avatarId");
        assertThat(exists(first)).isFalse();
        b.get("/api/session").andExpect(jsonPath("$.user.avatarId").value(third));
    }

    @Test
    void customIdFindsTheProfileAndMustBeUnique() throws Exception {
        Browser an = login("z11395003@yuntech.edu.tw", "張小安");
        Browser bei = login("z11395004@yuntech.edu.tw", "李小北");
        String id = json(profile(an, "Koi_An").andExpect(status().isOk())
                .andExpect(jsonPath("$.handle").value("koi_an")), "$.id");

        // 自訂 ID 不分大小寫；原本的編號也還能用
        mvc.perform(get("/api/users/KOI_AN")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id));
        mvc.perform(get("/api/users/" + id)).andExpect(jsonPath("$.handle").value("koi_an"));

        profile(bei, "koi_an").andExpect(status().is(422)).andExpect(jsonPath("$.detail").value("這個 ID 已經有人使用"));
        profile(bei, "k").andExpect(status().is(422));

        profile(an, "").andExpect(jsonPath("$.handle").value(nullValue()));
        mvc.perform(get("/api/users/koi_an")).andExpect(status().isNotFound());
    }

    private static ResultActions profile(Browser who, String handle) throws Exception {
        return who.perform(put("/api/me").contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"小名\",\"bio\":\"\",\"publicProfile\":true,\"handle\":\"" + handle + "\"}"));
    }

    private static ResultActions avatar(Browser who, MediaType type, byte[] bytes) throws Exception {
        return who.perform(put("/api/me/avatar").contentType(type).content(bytes));
    }

    private void age(String imageId) {
        jdbc.sql("UPDATE images SET created_at = now() - interval '2 days' WHERE id = ?").param(imageId).update();
    }

    private boolean exists(String imageId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM images WHERE id = ?)").param(imageId).query(Boolean.class)
                .single();
    }
}
