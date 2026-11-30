package finance.core;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static finance.core.Wallet.Type.EXPENSE;
import static finance.core.Wallet.Type.INCOME;
import static org.junit.jupiter.api.Assertions.*;

class WalletTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);
    private final Wallet wallet = new Wallet();

    @Test
    void calculatesAssignmentExample() {
        record Entry(Wallet.Type type, String name, String amount) {}
        var entries = List.of(new Entry(EXPENSE, "Еда", "300"), new Entry(EXPENSE, "Еда", "500"),
                new Entry(EXPENSE, "Развлечения", "3000"), new Entry(EXPENSE, "Коммунальные услуги", "3000"),
                new Entry(EXPENSE, "Такси", "1500"), new Entry(INCOME, "Зарплата", "20000"),
                new Entry(INCOME, "Зарплата", "40000"), new Entry(INCOME, "Бонус", "3000"));
        entries.stream().map(entry -> new Wallet.Category(entry.type(), entry.name())).distinct()
                .forEach(category -> wallet.addCategory(category.type(), category.name()));
        entries.forEach(entry -> wallet.addOperation(entry.type(), entry.name(), entry.amount(), DAY));
        wallet.setBudget("Еда", "4000");
        wallet.setBudget("Развлечения", "3000");
        wallet.setBudget("Коммунальные услуги", "2500");

        var report = wallet.report(null, null, List.of());
        assertEquals(new BigDecimal("63000.00"), report.income());
        assertEquals(new BigDecimal("8300.00"), report.expense());
        assertEquals(new BigDecimal("54700.00"), report.balance());
        assertEquals(new BigDecimal("60000.00"), report.totals().get(new Wallet.Category(INCOME, "Зарплата")));
        assertEquals(new BigDecimal("-500.00"), report.budgets().get("Коммунальные услуги").remaining());
        assertEquals(new BigDecimal("3200.00"), report.budgets().get("Еда").remaining());
        assertEquals(new BigDecimal("0.00"), report.budgets().get("Развлечения").remaining());
    }

    @Test
    void filtersSeveralCategoriesAndInclusiveDates() {
        wallet.addCategory(EXPENSE, "Food");
        wallet.addCategory(EXPENSE, "Taxi");
        wallet.addCategory(EXPENSE, "Books");
        wallet.addOperation(EXPENSE, "Food", "10", DAY.minusDays(1));
        wallet.addOperation(EXPENSE, "Food", "20", DAY);
        wallet.addOperation(EXPENSE, "Taxi", "30", DAY.plusDays(1));
        wallet.addOperation(EXPENSE, "Books", "99", DAY);
        assertEquals(new BigDecimal("50.00"),
                wallet.report(DAY, DAY.plusDays(1), List.of("food", "Taxi", "Food")).expense());
    }

    @Test
    void rejectsUnknownSelectedCategories() {
        assertThrows(IllegalArgumentException.class, () -> wallet.report(null, null, List.of("Missing")));
    }

    @Test
    void rejectsReversedDateRange() {
        assertThrows(IllegalArgumentException.class, () -> wallet.report(DAY, DAY.minusDays(1), List.of()));
    }

    @Test
    void acceptsCommaAndAddsMoneyExactly() {
        wallet.addCategory(INCOME, "Salary");
        wallet.addOperation(INCOME, "Salary", "0,10", DAY);
        wallet.addOperation(INCOME, "Salary", "0.20", DAY);
        assertEquals(new BigDecimal("0.30"), wallet.balance());
    }

    @Test
    void rejectsInvalidAmountsWithoutAddingOperations() {
        wallet.addCategory(EXPENSE, "Food");
        for (String value : List.of("", "-1", "0", "1.234", "NaN", "1e4")) {
            assertThrows(IllegalArgumentException.class, () -> wallet.addOperation(EXPENSE, "Food", value, DAY));
        }
        assertTrue(wallet.snapshot().operations().isEmpty());
    }

    @Test
    void rejectsCaseInsensitiveDuplicateCategories() {
        wallet.addCategory(EXPENSE, "Food");
        assertThrows(IllegalArgumentException.class, () -> wallet.addCategory(EXPENSE, " food "));
    }

    @Test
    void separatesTypesWithinTheSameCategoryName() {
        wallet.addCategory(EXPENSE, "Other");
        wallet.addCategory(INCOME, "Other");
        wallet.addOperation(EXPENSE, "Other", "20", DAY);
        wallet.addOperation(INCOME, "Other", "35", DAY);
        assertEquals(new BigDecimal("15.00"), wallet.report(null, null, List.of("other")).balance());
    }

    @Test
    void renamesCategoryAndKeepsHistoryAndBudget() {
        wallet.addCategory(EXPENSE, "Food");
        wallet.setBudget("Food", "50");
        wallet.addOperation(EXPENSE, "Food", "20", DAY);
        wallet.renameCategory(EXPENSE, "Food", "Groceries");
        var report = wallet.report(null, null, List.of("Groceries"));
        assertEquals(new BigDecimal("20.00"), report.expense());
        assertEquals(new BigDecimal("30.00"), report.budgets().get("Groceries").remaining());
    }

    @Test
    void protectsCategoriesWithOperations() {
        wallet.addCategory(INCOME, "Salary");
        wallet.addOperation(INCOME, "Salary", "100", DAY);
        assertThrows(IllegalArgumentException.class, () -> wallet.removeCategory(INCOME, "Salary"));
    }

    @Test
    void updatesAndRemovesBudget() {
        wallet.addCategory(EXPENSE, "Food");
        wallet.setBudget("Food", "100");
        wallet.setBudget("Food", "50");
        assertEquals(new BigDecimal("50.00"), wallet.report(null, null, List.of()).budgets().get("Food").limit());
        wallet.removeBudget("Food");
        assertTrue(wallet.report(null, null, List.of()).budgets().isEmpty());
    }

    @Test
    void flagsEightyPercentButDoesNotFlagBelowIt() {
        wallet.addCategory(EXPENSE, "Food");
        wallet.setBudget("Food", "100");
        wallet.addOperation(EXPENSE, "Food", "79.99", DAY);
        assertFalse(wallet.alerts().stream().anyMatch(alert -> alert.contains("80%")));
        wallet.addOperation(EXPENSE, "Food", "0.01", DAY);
        assertTrue(wallet.alerts().stream().anyMatch(alert -> alert.contains("80%")));
    }

    @Test
    void flagsZeroBalanceAfterAnOperation() {
        wallet.addCategory(INCOME, "Salary");
        wallet.addCategory(EXPENSE, "Food");
        wallet.addOperation(INCOME, "Salary", "10", DAY);
        wallet.addOperation(EXPENSE, "Food", "10", DAY);
        assertTrue(wallet.alerts().stream().anyMatch(alert -> alert.contains("нулю")));
    }
}
