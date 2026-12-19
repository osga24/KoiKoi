package koikoi.server.security;

import org.springframework.core.MethodParameter;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import koikoi.core.service.AuthService;
import koikoi.core.user.User;

/**
 * 讓 controller 直接以 {@link User} 參數取得目前使用者；每次請求重新讀取角色（規格 10.5）。
 * 未登入時為 null。
 */
@Component
public class CurrentUserResolver implements HandlerMethodArgumentResolver {
    private final AuthService auth;

    public CurrentUserResolver(AuthService auth) {
        this.auth = auth;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return User.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav, NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }
        // 帳號已不存在（例如資料庫重建）時視為未登入
        return auth.findUser(authentication.getName())
                .orElseThrow(() -> new InsufficientAuthenticationException("請重新登入"));
    }
}
