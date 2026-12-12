package com.faber.api.base.admin.biz;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.faber.api.base.admin.entity.User;
import com.faber.api.base.admin.mapper.UserMapper;
import com.faber.core.config.redis.annotation.FaCacheable;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AuthUserQuery {
    private final UserMapper mapper;

    public record AuthUser(String id, String username, String name, Boolean status, Boolean adminEnabled) {
        User toUser() {
            User user = new User();
            user.setId(id);
            user.setUsername(username);
            user.setName(name);
            user.setStatus(status);
            user.setAdminEnabled(adminEnabled);
            return user;
        }
    }

    @FaCacheable(name = UserMapper.AUTH_CACHE, key = "#userId", tenant = false, expire = 300, coordinated = true)
    public AuthUser find(String userId) {
        User user = mapper.selectOne(Wrappers.<User>lambdaQuery()
                .select(User::getId, User::getUsername, User::getName, User::getStatus, User::getAdminEnabled)
                .eq(User::getId, userId));
        return user == null ? null : new AuthUser(user.getId(), user.getUsername(), user.getName(),
                user.getStatus(), user.getAdminEnabled());
    }
}
