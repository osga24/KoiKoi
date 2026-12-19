package koikoi.core.repository;

import java.util.Optional;

import koikoi.core.user.User;

/** 載入的使用者不含角色，角色由 {@link MemberRepository} 另外組成。 */
public interface UserRepository extends Repository<String, User> {
    Optional<User> findByEmail(String email);

    String nextId();
}
