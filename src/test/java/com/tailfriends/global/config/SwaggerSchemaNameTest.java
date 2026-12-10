package com.tailfriends.global.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * springdoc은 스키마 이름으로 클래스의 단순 이름을 쓴다. 이름이 같은 record가 둘이면 문서에서 하나로 합쳐져
 * 한쪽 필드가 사라진다(예: 요청과 응답의 Section). 이름이 겹치면 @Schema(name)으로 구분한다.
 * API에 나오는 dto·domain 패키지만 본다. 외부 API(OAuth, AI) 응답을 읽는 내부 record는 문서에 나오지 않는다.
 */
class SwaggerSchemaNameTest {

    @Test
    void API_요청_응답_record의_스키마_이름이_겹치지_않는다() {
        Map<String, List<String>> classesBySchemaName = recordsUnder("com.tailfriends").stream()
                .filter(type -> type.getPackageName().endsWith(".dto") || type.getPackageName().endsWith(".domain"))
                .collect(Collectors.groupingBy(SwaggerSchemaNameTest::schemaName,
                        Collectors.mapping(Class::getName, Collectors.toList())));

        assertThat(classesBySchemaName)
                .allSatisfy((name, classes) -> assertThat(classes).as("스키마 이름 %s", name).hasSize(1));
    }

    private static String schemaName(Class<?> type) {
        Schema schema = type.getAnnotation(Schema.class);
        return schema != null && !schema.name().isBlank() ? schema.name() : type.getSimpleName();
    }

    private static List<Class<?>> recordsUnder(String basePackage) {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return true;
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(Record.class));
        return scanner.findCandidateComponents(basePackage).stream()
                .map(definition -> ClassUtils.resolveClassName(definition.getBeanClassName(), null))
                .collect(Collectors.toList());
    }
}
