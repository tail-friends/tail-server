package com.tailfriends.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.servers.Server;
import org.junit.jupiter.api.Test;

class SwaggerConfigTest {

    private final SwaggerConfig swaggerConfig = new SwaggerConfig();

    @Test
    void 서버_주소를_정하면_Try_it_out이_그_주소로_요청한다() {
        OpenAPI openApi = swaggerConfig.openAPI("https://tail-api.https.gsmsv.site");

        assertThat(openApi.getServers()).extracting(Server::getUrl)
                .containsExactly("https://tail-api.https.gsmsv.site");
    }

    @Test
    void 서버_주소가_비어_있으면_문서를_연_주소를_쓰도록_비워_둔다() {
        OpenAPI openApi = swaggerConfig.openAPI("");

        assertThat(openApi.getServers()).isNull();
    }
}
