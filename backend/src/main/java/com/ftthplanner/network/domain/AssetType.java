package com.ftthplanner.network.domain;

/** Point assets (ck_assets_type). FAT covers FDB/FAT distribution boxes; CUSTOMER is the ONT/premises. */
public enum AssetType {
    OLT,
    FDT,
    FAT,
    SPLITTER,
    SPLICE_CLOSURE,
    HANDHOLE,
    POLE,
    CUSTOMER
}
