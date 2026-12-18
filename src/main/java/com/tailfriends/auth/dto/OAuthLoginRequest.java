package com.tailfriends.auth.dto;

import com.tailfriends.user.domain.Provider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * redirectUri는 앱이 인가 코드를 받을 때 쓴 값과 같아야 한다. (소셜 서비스가 대조한다)
 * 앱의 구글(Google Sign-In SDK의 serverAuthCode)·애플 로그인은 redirect URI 없이 교환하므로 비워도 된다.
 * 그 밖에는 필수이며, 비어 있으면 OAuthService가 INVALID_INPUT을 던진다.
 */
public record OAuthLoginRequest(
        @NotNull Provider provider,
        @NotBlank String code,
        String redirectUri
) {
}
