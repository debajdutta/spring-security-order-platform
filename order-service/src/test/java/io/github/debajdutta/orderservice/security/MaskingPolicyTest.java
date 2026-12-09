package io.github.debajdutta.orderservice.security;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The masking function: the first letter of each word, so a masked value is recognisable as masked. */
class MaskingPolicyTest {

    @Test
    void eachWordKeepsItsFirstLetter() {
        assertThat(MaskingPolicy.mask("Jane Doe")).isEqualTo("J*** D***");
        assertThat(MaskingPolicy.mask("Madonna")).isEqualTo("M***");
        assertThat(MaskingPolicy.mask("  Mary   Ann  Smith ")).isEqualTo("M*** A*** S***");
    }

    @Test
    void emptyValuesStayAsTheyAre() {
        assertThat(MaskingPolicy.mask(null)).isNull();
        assertThat(MaskingPolicy.mask("")).isEmpty();
        assertThat(MaskingPolicy.mask("   ")).isEqualTo("   ");
    }
}
