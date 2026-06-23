package org.learn.dmgtakehome.template;

import org.junit.jupiter.api.Test;
import org.learn.dmgtakehome.common.error.ApiException;

import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateRendererTest {

    private final TemplateRenderer renderer = new TemplateRenderer();

    @Test
    void substitutesAllVariables() {
        String out = renderer.render("Hello {{name}}, welcome to {{product}}.",
                Map.of("name", "Sam", "product", "Notif"));
        assertThat(out).isEqualTo("Hello Sam, welcome to Notif.");
    }

    @Test
    void toleratesWhitespaceInPlaceholders() {
        assertThat(renderer.render("Hi {{ name }}", Map.of("name", "Sam"))).isEqualTo("Hi Sam");
    }

    @Test
    void missingVariableThrowsBadRequest() {
        assertThatThrownBy(() -> renderer.render("Hi {{name}} from {{product}}", Map.of("name", "Sam")))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("product");
    }

    @Test
    void nullTemplateReturnsNull() {
        assertThat(renderer.render(null, Map.of())).isNull();
    }

    @Test
    void replacementValuesAreTreatedLiterally() {
        // A value containing $ or backslash must not break regex replacement.
        assertThat(renderer.render("price {{p}}", Map.of("p", "$5\\off"))).isEqualTo("price $5\\off");
    }

    @Test
    void extractsVariableNames() {
        assertThat(renderer.variableNames("{{a}} {{b}} {{a}}")).isEqualTo(Set.of("a", "b"));
    }
}
