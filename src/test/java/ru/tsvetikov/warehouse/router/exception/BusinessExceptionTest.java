package ru.tsvetikov.warehouse.router.exception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;

class BusinessExceptionTest {

    @Test
    void shouldUseDefaultMessageWhenOnlyCodeProvided() {
        var ex = new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);

        assertThat(ex.getMessage()).isEqualTo("Category not found");
        assertThat(ex.getCode()).isEqualTo(ErrorCode.CATEGORY_NOT_FOUND);
        assertThat(ex.getCause()).isNull();
    }

    @ParameterizedTest(name = "[{index}] message = ''{0}''")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    void shouldUseDefaultMessageWhenMessageIsNullOrBlank(String message) {
        var ex = new BusinessException(ErrorCode.CATEGORY_NOT_FOUND, message);

        assertThat(ex.getMessage()).isEqualTo("Category not found");
        assertThat(ex.getCause()).isNull();
    }

    @Test
    void shouldUseCustomMessageWhenMessageIsProvided() {
        var ex = new BusinessException(ErrorCode.CATEGORY_NOT_FOUND, "Category with id 42 not found");

        assertThat(ex.getMessage()).isEqualTo("Category with id 42 not found");
        assertThat(ex.getCause()).isNull();
    }

    @Test
    void shouldUseCustomMessageAndCauseWhenBothProvided() {
        var cause = new RuntimeException("db down");
        var ex = new BusinessException(ErrorCode.CONFLICT, "Conflict occurred", cause);

        assertThat(ex.getMessage()).isEqualTo("Conflict occurred");
        assertThat(ex.getCause()).isSameAs(cause);
    }

    @Test
    void shouldUseDefaultMessageWhenMessageAndCauseAreNull() {
        var ex = new BusinessException(ErrorCode.CONFLICT, null, null);

        assertThat(ex.getMessage()).isEqualTo("Resource conflict");
        assertThat(ex.getCause()).isNull();
    }

    @Test
    @SuppressWarnings("ThrowableNotThrown")
    void shouldThrowNullPointerExceptionWhenCodeIsNull() {
        assertThatThrownBy(() -> new BusinessException(null, "msg"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("ErrorCode");
    }

    @Test
    @SuppressWarnings("ThrowableNotThrown")
    void shouldThrowNullPointerExceptionWhenOnlyNullCodeProvided() {
        assertThatThrownBy(() -> new BusinessException(null))
                .isInstanceOf(NullPointerException.class);
    }
}