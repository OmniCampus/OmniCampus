package pt.ua.tqs.omnicampus.fleet.api;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import pt.ua.tqs.omnicampus.config.OpenApiConfig;
import pt.ua.tqs.omnicampus.payments.application.DamagePriceList;

/** The client's price list of damage (SCRUM-60, BR-22), from which the operator chooses at an inspection. */
@Tag(name = OpenApiConfig.BIKES)
@RestController
@RequestMapping("/api/bikes/damage-prices")
public class DamagePriceController {

    /** What a damaged item costs, in EUR. */
    public record DamagePrice(String item, BigDecimal price) {
    }

    private final DamagePriceList prices;

    public DamagePriceController(DamagePriceList prices) {
        this.prices = prices;
    }

    @GetMapping
    @Operation(summary = "The price list of damage that an inspection can record, by item (operator)")
    public List<DamagePrice> list() {
        return prices.prices().entrySet().stream()
            .map(entry -> new DamagePrice(entry.getKey(), entry.getValue()))
            .sorted((a, b) -> a.item().compareTo(b.item()))
            .toList();
    }
}
