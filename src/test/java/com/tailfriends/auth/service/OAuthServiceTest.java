package com.tailfriends.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.tailfriends.auth.client.OAuthClient;
import com.tailfriends.auth.client.OAuthUserInfo;
import com.tailfriends.auth.dto.OAuthLoginRequest;
import com.tailfriends.auth.dto.OAuthLoginResponse;
import com.tailfriends.global.exception.BusinessException;
import com.tailfriends.global.exception.ErrorCode;
import com.tailfriends.user.domain.Provider;
import java.util.List;
import org.junit.jupiter.api.Test;

class OAuthServiceTest {

    private final OAuthClient kakao = mock(OAuthClient.class);
    private final OAuthClient google = mock(OAuthClient.class);
    private final SignInService signInService = mock(SignInService.class);
    private final OAuthService oauthService = new OAuthService(List.of(kakao, google), signInService);

    @Test
    void 요청한_로그인_방식의_클라이언트로_사용자_정보를_가져와_로그인한다() {
        OAuthUserInfo userInfo = new OAuthUserInfo("4215", "망고집사", null);
        OAuthLoginResponse expected = new OAuthLoginResponse("access", "refresh", true,
                new OAuthLoginResponse.LoginUser(1L, "망고집사"));
        given(kakao.provider()).willReturn(Provider.KAKAO);
        given(kakao.fetchUser("auth-code", "https://app.example/callback")).willReturn(userInfo);
        given(signInService.signIn(Provider.KAKAO, userInfo)).willReturn(expected);

        OAuthLoginResponse response = oauthService.login(
                new OAuthLoginRequest(Provider.KAKAO, "auth-code", "https://app.example/callback"), false);

        assertThat(response).isEqualTo(expected);
    }

    @Test
    void 웹_요청이면_웹용으로_사용자_정보를_가져온다() {
        OAuthUserInfo userInfo = new OAuthUserInfo("001234.abcd", null, null);
        given(kakao.provider()).willReturn(Provider.KAKAO);
        given(kakao.fetchUserForWeb("auth-code", "https://admin.example/callback")).willReturn(userInfo);

        oauthService.login(new OAuthLoginRequest(Provider.KAKAO, "auth-code", "https://admin.example/callback"), true);

        verify(signInService).signIn(Provider.KAKAO, userInfo);
        verify(kakao, never()).fetchUser(any(), any());
    }

    @Test
    void 앱의_구글_로그인은_redirectUri_없이_교환한다() {
        OAuthUserInfo userInfo = new OAuthUserInfo("1098765", "김사육", null);
        given(google.provider()).willReturn(Provider.GOOGLE);
        given(google.fetchUser("server-auth-code", null)).willReturn(userInfo);

        oauthService.login(new OAuthLoginRequest(Provider.GOOGLE, "server-auth-code", null), false);

        verify(signInService).signIn(Provider.GOOGLE, userInfo);
    }

    @Test
    void 카카오는_redirectUri가_없으면_INVALID_INPUT() {
        given(kakao.provider()).willReturn(Provider.KAKAO);

        assertThatThrownBy(() -> oauthService.login(new OAuthLoginRequest(Provider.KAKAO, "auth-code", " "), false))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
        verify(kakao, never()).fetchUser(any(), any());
    }

    @Test
    void 웹의_구글_로그인은_redirectUri가_없으면_INVALID_INPUT() {
        given(google.provider()).willReturn(Provider.GOOGLE);

        assertThatThrownBy(() -> oauthService.login(new OAuthLoginRequest(Provider.GOOGLE, "auth-code", null), true))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
        verify(google, never()).fetchUserForWeb(any(), any());
    }

    @Test
    void 지원하지_않는_로그인_방식이면_INVALID_INPUT() {
        given(kakao.provider()).willReturn(Provider.KAKAO);
        given(google.provider()).willReturn(Provider.GOOGLE);

        assertThatThrownBy(() -> oauthService.login(
                new OAuthLoginRequest(Provider.APPLE, "auth-code", "https://app.example/callback"), false))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
