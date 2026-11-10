package pt.ua.tqs.omnicampus.unit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import pt.ua.tqs.omnicampus.domain.CampusNode;

class CampusNodeTest {

    @Test
    @DisplayName("CampusNode entity holds properties accurately")
    void testCampusNodeProperties() {
        CampusNode node = new CampusNode("node-1", "Library", "ACTIVE");

        assertThat(node.getId()).isEqualTo("node-1");
        assertThat(node.getName()).isEqualTo("Library");
        assertThat(node.getStatus()).isEqualTo("ACTIVE");

        node.setName("Library Central");
        node.setStatus("MAINTENANCE");

        assertThat(node.getName()).isEqualTo("Library Central");
        assertThat(node.getStatus()).isEqualTo("MAINTENANCE");
    }
}
