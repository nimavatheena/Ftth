package com.ftthplanner.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.network.domain.AssetType;
import com.ftthplanner.network.domain.NetworkAsset;
import com.ftthplanner.network.dto.AssetAttributes;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AssetLayerTest {

    private final AssetLayer layer = new AssetLayer(mock(NetworkAssetRepository.class));

    private static AssetAttributes attrs(AssetType type, Integer capacity, String ratio, Integer homes) {
        return new AssetAttributes(type, null, null, null, capacity, ratio, homes, null, null);
    }

    @Test
    void splitterCapacityDefaultsToItsOutputCount() {
        NetworkAsset a = new NetworkAsset(UUID.randomUUID());
        layer.apply(a, attrs(AssetType.SPLITTER, null, "1:32", null));
        assertThat(a.getCapacity()).isEqualTo(32);

        layer.apply(a, attrs(AssetType.SPLITTER, 16, "1:32", null));
        assertThat(a.getCapacity()).as("explicit capacity wins").isEqualTo(16);
    }

    @Test
    void splitterRatioOnlyOnSplitters() {
        NetworkAsset a = new NetworkAsset(UUID.randomUUID());
        assertThatThrownBy(() -> layer.apply(a, attrs(AssetType.FAT, null, "1:8", null)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("splitters only");
    }

    @Test
    void homesCountOnlyOnCustomers() {
        NetworkAsset a = new NetworkAsset(UUID.randomUUID());
        assertThatThrownBy(() -> layer.apply(a, attrs(AssetType.POLE, null, null, 3)))
                .isInstanceOf(BadRequestException.class);
        layer.apply(a, attrs(AssetType.CUSTOMER, null, null, 3));
        assertThat(a.getHomesCount()).isEqualTo(3);
    }

    @Test
    void layerPaths() {
        assertThat(Layer.fromPath("cables")).isEqualTo(Layer.CABLES);
        assertThat(Layer.ZONES.auditType()).isEqualTo("ZONE");
        assertThatThrownBy(() -> Layer.fromPath("roads")).isInstanceOf(NotFoundException.class);
        for (Layer l : Layer.values()) {
            assertThat(Layer.PATH_PATTERN.split("\\|")).contains(l.path());
        }
    }
}
