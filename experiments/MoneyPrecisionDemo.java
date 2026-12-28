import java.math.BigDecimal;
import java.math.RoundingMode;

public class MoneyPrecisionDemo {
    public static void main(String[] args){
        double a = 0.1;
        double b = 0.2;
        System.out.println("Double result: " + (a+b));

        BigDecimal x = new BigDecimal("0.1");
        BigDecimal y = new BigDecimal("0.2");

        BigDecimal result = x.add(y);
        System.out.println("BigDecimal result: " + result);

        BigDecimal unitPrice = new BigDecimal("19.99");
        int quantity = 3;
        BigDecimal totalPrice = unitPrice.multiply(BigDecimal.valueOf(quantity));

        System.out.println("Total price: " + totalPrice);

        BigDecimal discountRate = new BigDecimal("0.10");
        BigDecimal discount = totalPrice.multiply(discountRate)
                .setScale(2, RoundingMode.HALF_DOWN);
        BigDecimal finalPrice = totalPrice.subtract(discount);

        System.out.println("Discount: $" + discount);
        System.out.println("Final price: $" + finalPrice);
    }
}
