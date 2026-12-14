package tpa.network.userservice.infrastructure.adapter.out.persistence.adapter;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import tpa.network.userservice.domain.exception.EmailTakenException;
import tpa.network.userservice.domain.model.user.User;
import tpa.network.userservice.infrastructure.adapter.out.persistence.mapper.UserPersistenceMapper;
import tpa.network.userservice.infrastructure.adapter.out.persistence.mongodb.document.UserDocument;
import tpa.network.userservice.infrastructure.adapter.out.persistence.mongodb.repository.UserRepository;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserRepositoryAdapterTest {

    private static final String HASH = "$2a$10$py6GcMfLnOXGoMV3CBpRiuBGo9AsbKD0aaPn684fmXjrkWqKyh50y";

    private final UserRepository repository = mock();
    private final UserPersistenceMapper mapper = new UserPersistenceMapper();

    @Test
    void refusesASecondAccountForTheSameEmail() {
        when(repository.save(any())).thenThrow(new DuplicateKeyException("E11000"));

        assertThatThrownBy(() -> new UserCommandRepositoryAdapter(repository, mapper).insert(User.create("Maya", "maya@example.com", HASH)))
                .isInstanceOf(EmailTakenException.class);
    }

    @Test
    void findsAnAccountWhateverTheCapitals() {
        when(repository.findByEmail("maya@example.com")).thenReturn(Optional.of(new UserDocument("1", "Maya", "maya@example.com", HASH)));

        assertThat(new UserQueryRepositoryAdapter(repository, mapper).findByEmail("Maya@Example.com")).isPresent();
    }
}
