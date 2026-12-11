package com.tailfriends.auth.service;

import com.tailfriends.auth.client.OAuthClient;
import com.tailfriends.auth.client.OAuthUserInfo;
import com.tailfriends.auth.dto.OAuthLoginRequest;
import com.tailfriends.auth.dto.OAuthLoginResponse;
import com.tailfriends.global.exception.BusinessException;
import com.tailfriends.global.exception.ErrorCode;
import com.tailfriends.user.domain.Provider;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 소셜 로그인. 소셜 서버 호출은 DB 트랜잭션 밖에서 하고, 가입·토큰 발급만 SignInService에서 한 트랜잭션으로 처리한다.
 */
@Service
@RequiredArgsConstructor
public class OAuthService {

    private final List<OAuthClient> oauthClients;
    private final SignInService signInService;

    /**
     * @param web 관리자 웹에서 받은 인가 코드면 true. 애플은 웹이면 Services ID로 교환한다
     */
    public OAuthLoginResponse login(OAuthLoginRequest request, boolean web) {
        OAuthClient client = oauthClients.stream()
                .filter(candidate -> candidate.provider() == request.provider())
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_INPUT, "아직 지원하지 않는 로그인 방식이에요"));
        if (!StringUtils.hasText(request.redirectUri()) && !redirectUriOptional(request.provider(), web)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "redirectUri가 필요해요");
        }
        OAuthUserInfo userInfo = web
                ? client.fetchUserForWeb(request.code(), request.redirectUri())
                : client.fetchUser(request.code(), request.redirectUri());
        return signInService.signIn(request.provider(), userInfo);
    }

    /**
     * 앱의 구글 로그인은 Google Sign-In SDK의 serverAuthCode를, 앱의 애플 로그인은 iOS 인가 코드를
     * redirect URI 없이 교환한다. 카카오와 웹 로그인은 인가 요청 때의 redirect URI가 있어야 한다.
     */
    private static boolean redirectUriOptional(Provider provider, boolean web) {
        return !web && (provider == Provider.GOOGLE || provider == Provider.APPLE);
    }
}
