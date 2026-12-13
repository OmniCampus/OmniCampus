package pt.ua.tqs.omnicampus.payments.application;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import pt.ua.tqs.omnicampus.domain.InvalidRequestException;

/**
 * The client's price list of damage (SCRUM-60, BR-22), {@code app.fines.damage.prices}: what each damaged item costs
 * the user who had the bike last.
 */
@ConfigurationProperties("app.fines.damage")
public record DamagePriceList(Map<String, BigDecimal> prices) {

    public DamagePriceList {
        prices = prices == null ? Map.of() : Map.copyOf(prices);
    }

    /** The price of the item, named as in the list (case ignored); an item not in the list is refused. */
    public BigDecimal priceOf(String item) {
        BigDecimal price = prices.get(item.toUpperCase(Locale.ROOT));
        if (price == null) {
            throw new InvalidRequestException("unknown damage item: " + item);
        }
        return price;
    }
}
