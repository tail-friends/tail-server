package com.tailfriends.global.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

    private static final String BEARER_AUTH = "bearerAuth";

    /**
     * @param serverUrl "Try it out"이 요청을 보낼 서버 주소(app.swagger.server-url). 비우면 springdoc이 문서를 연
     *                  요청의 주소를 쓴다. 운영은 프록시 뒤라 https 주소를 정해 둔다
     */
    @Bean
    public OpenAPI openAPI(@Value("${app.swagger.server-url:}") String serverUrl) {
        OpenAPI openApi = new OpenAPI()
                .info(new Info()
                        .title("꼬리친구 API")
                        .description("꼬리친구 백엔드 API 문서")
                        .version("v1"))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
        if (!serverUrl.isBlank()) {
            openApi.servers(List.of(new Server().url(serverUrl)));
        }
        return openApi;
    }
}
