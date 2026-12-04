package com.ftthplanner.common.web;

import com.ftthplanner.common.error.BadRequestException;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Rejects {@code ?sort=} values outside an allow-list with 400. Unknown properties would otherwise
 * surface from Hibernate as a 500, and the list also keeps clients from sorting on internal columns.
 */
public final class SortGuard {

    private SortGuard() {}

    public static Pageable allow(Pageable pageable, Set<String> allowed) {
        for (Sort.Order order : pageable.getSort()) {
            if (!allowed.contains(order.getProperty())) {
                throw new BadRequestException("Unknown sort property '" + order.getProperty() + "'. Allowed: "
                        + String.join(", ", allowed.stream().sorted().toList()));
            }
        }
        return pageable;
    }
}
