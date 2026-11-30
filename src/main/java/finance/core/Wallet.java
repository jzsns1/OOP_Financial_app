package finance.core;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

public final class Wallet {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal WARNING_LEVEL = new BigDecimal("0.80");
    private static final Pattern AMOUNT = Pattern.compile("[0-9]{1,12}([.,][0-9]{1,2})?");
    private static final String TRANSFERS = "Переводы";

    private final Set<Category> categories = new LinkedHashSet<>();
    private final List<Operation> operations = new ArrayList<>();
    private final Map<Category, BigDecimal> budgets = new LinkedHashMap<>();

    public enum Type { INCOME, EXPENSE }

    public record Category(Type type, String name) {
        public Category {
            if (type == null || name == null || name.isBlank() || name.strip().length() > 60
                    || name.codePoints().anyMatch(Character::isISOControl)) {
                throw new IllegalArgumentException("Укажите название категории длиной от 1 до 60 символов.");
            }
            name = name.strip().equalsIgnoreCase(TRANSFERS) ? TRANSFERS : name.strip();
        }
    }

    public record Operation(Category category, BigDecimal amount, LocalDate date, String counterparty) {
        public Operation {
            if (category == null || date == null) {
                throw new IllegalArgumentException("Для операции обязательны категория и дата.");
            }
            amount = validateAmount(amount);
            if (isTransfer(category)) {
                FinanceService.validateLogin(counterparty);
            } else if (counterparty != null) {
                throw new IllegalArgumentException("Контрагент указывается только для перевода.");
            }
        }
    }

    public record Budget(Category category, BigDecimal limit) {
        public Budget {
            if (category == null || category.type() != Type.EXPENSE) {
                throw new IllegalArgumentException("Бюджет задаётся для категории расходов.");
            }
            limit = validateAmount(limit);
        }
    }

    public record Snapshot(List<Category> categories, List<Operation> operations, List<Budget> budgets) {
        public Snapshot {
            if (categories == null || operations == null || budgets == null) {
                throw new IllegalArgumentException("Снимок должен содержать категории, операции и бюджеты.");
            }
            if (categories.stream().anyMatch(Objects::isNull) || operations.stream().anyMatch(Objects::isNull)
                    || budgets.stream().anyMatch(Objects::isNull)) {
                throw new IllegalArgumentException("Снимок содержит пустую запись.");
            }
            categories = List.copyOf(categories);
            operations = List.copyOf(operations);
            budgets = List.copyOf(budgets);
        }
    }

    public record BudgetStatus(BigDecimal limit, BigDecimal spent) {
        public BigDecimal remaining() {
            return limit.subtract(spent);
        }
    }

    public record Report(BigDecimal income, BigDecimal expense, Map<Category, BigDecimal> totals,
                         Map<String, BudgetStatus> budgets, int operationCount) {
        public BigDecimal balance() {
            return income.subtract(expense);
        }
    }

    public void addCategory(Type type, String name) {
        Category category = new Category(type, name);
        requireEditable(category);
        insertCategory(category);
    }

    public void renameCategory(Type type, String previousName, String newName) {
        Category previous = requireCategory(type, previousName);
        Category replacement = new Category(type, newName);
        requireEditable(previous);
        requireEditable(replacement);
        if (previous.equals(replacement)) {
            return;
        }
        Category duplicate = findCategory(type, replacement.name());
        if (duplicate != null && !duplicate.equals(previous)) {
            throw new IllegalArgumentException("Категория уже существует: " + replacement.name());
        }
        categories.remove(previous);
        categories.add(replacement);
        operations.replaceAll(operation -> operation.category().equals(previous)
                ? new Operation(replacement, operation.amount(), operation.date(), null) : operation);
        BigDecimal limit = budgets.remove(previous);
        if (limit != null) {
            budgets.put(replacement, limit);
        }
    }

    public void removeCategory(Type type, String name) {
        Category category = requireCategory(type, name);
        requireEditable(category);
        if (operations.stream().anyMatch(operation -> operation.category().equals(category))) {
            throw new IllegalArgumentException("Нельзя удалить категорию, в которой есть операции.");
        }
        budgets.remove(category);
        categories.remove(category);
    }

    public void addOperation(Type type, String name, String amount, LocalDate date) {
        Category category = requireCategory(type, name);
        requireEditable(category);
        operations.add(new Operation(category, parseAmount(amount), date, null));
    }

    void addTransfer(Type type, BigDecimal amount, LocalDate date, String counterparty) {
        Category category = new Category(type, TRANSFERS);
        Operation operation = new Operation(category, amount, date, counterparty);
        categories.add(category);
        operations.add(operation);
    }

    public void setBudget(String name, String amount) {
        Category category = requireCategory(Type.EXPENSE, name);
        budgets.put(category, parseAmount(amount));
    }

    public void removeBudget(String name) {
        Category category = requireCategory(Type.EXPENSE, name);
        if (budgets.remove(category) == null) {
            throw new IllegalArgumentException("Для категории не установлен бюджет.");
        }
    }

    public BigDecimal balance() {
        BigDecimal result = ZERO;
        for (Operation operation : operations) {
            result = operation.category().type() == Type.INCOME
                    ? result.add(operation.amount()) : result.subtract(operation.amount());
        }
        return result;
    }

    public Report report(LocalDate from, LocalDate to, List<String> names) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("Начало периода должно быть не позже окончания.");
        }
        Set<String> selectedNames = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String name : names) {
            if (categories.stream().noneMatch(category -> category.name().equalsIgnoreCase(name))) {
                throw new IllegalArgumentException("Категория не найдена: " + name);
            }
            selectedNames.add(name);
        }
        Map<Category, BigDecimal> totals = new LinkedHashMap<>();
        for (Category category : categories) {
            if (selectedNames.isEmpty() || selectedNames.contains(category.name())) {
                totals.put(category, ZERO);
            }
        }

        BigDecimal income = ZERO;
        BigDecimal expense = ZERO;
        int count = 0;
        for (Operation operation : operations) {
            if (!totals.containsKey(operation.category()) || !inPeriod(operation.date(), from, to)) {
                continue;
            }
            totals.merge(operation.category(), operation.amount(), BigDecimal::add);
            if (operation.category().type() == Type.INCOME) {
                income = income.add(operation.amount());
            } else {
                expense = expense.add(operation.amount());
            }
            count++;
        }

        Map<String, BudgetStatus> budgetStatuses = new LinkedHashMap<>();
        budgetStatuses().forEach((category, status) -> {
            if (totals.containsKey(category)) {
                budgetStatuses.put(category.name(), status);
            }
        });
        return new Report(income, expense, Collections.unmodifiableMap(totals),
                Collections.unmodifiableMap(budgetStatuses), count);
    }

    public List<String> alerts() {
        List<String> result = new ArrayList<>();
        budgetStatuses().forEach((category, budget) -> {
            int comparison = budget.spent().compareTo(budget.limit());
            String prefix = category.name() + ": ";
            if (comparison > 0) {
                result.add(prefix + "Лимит превышен на " + budget.remaining().negate().toPlainString());
            } else if (comparison == 0) {
                result.add(prefix + "Лимит полностью использован.");
            } else if (budget.spent().compareTo(budget.limit().multiply(WARNING_LEVEL)) >= 0) {
                result.add(prefix + "Использовано не менее 80% бюджета.");
            }
        });
        int balanceSign = balance().signum();
        if (balanceSign < 0) {
            result.add("Расходы превысили доходы.");
        } else if (balanceSign == 0 && !operations.isEmpty()) {
            result.add("Баланс равен нулю.");
        }
        return List.copyOf(result);
    }

    public Snapshot snapshot() {
        var limits = budgets.entrySet().stream().map(entry -> new Budget(entry.getKey(), entry.getValue())).toList();
        return new Snapshot(new ArrayList<>(categories), new ArrayList<>(operations), new ArrayList<>(limits));
    }

    public static Wallet restore(Snapshot snapshot) {
        Wallet wallet = new Wallet();
        snapshot.categories().forEach(wallet::insertCategory);
        for (Operation operation : snapshot.operations()) {
            Category category = wallet.requireCategory(operation.category().type(), operation.category().name());
            wallet.operations.add(new Operation(category, operation.amount(), operation.date(), operation.counterparty()));
        }
        for (Budget budget : snapshot.budgets()) {
            Category category = wallet.requireCategory(Type.EXPENSE, budget.category().name());
            if (wallet.budgets.putIfAbsent(category, budget.limit()) != null) {
                throw new IllegalArgumentException("Дублирующийся бюджет: " + category.name());
            }
        }
        return wallet;
    }

    static BigDecimal parseAmount(String value) {
        if (value == null || !AMOUNT.matcher(value).matches()) {
            throw new IllegalArgumentException("Введите сумму с точкой или запятой, максимум два знака после разделителя.");
        }
        return validateAmount(new BigDecimal(value.replace(',', '.')));
    }

    private static BigDecimal validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.scale() < 0 || amount.scale() > 2
                || amount.precision() - amount.scale() > 12) {
            throw new IllegalArgumentException("Сумма должна быть положительной, до 12 цифр до разделителя и двух после.");
        }
        return amount.setScale(2);
    }

    private Map<Category, BudgetStatus> budgetStatuses() {
        Map<Category, BigDecimal> spent = new LinkedHashMap<>();
        for (Operation operation : operations) {
            if (budgets.containsKey(operation.category())) {
                spent.merge(operation.category(), operation.amount(), BigDecimal::add);
            }
        }
        Map<Category, BudgetStatus> result = new LinkedHashMap<>();
        budgets.forEach((category, limit) -> result.put(category,
                new BudgetStatus(limit, spent.getOrDefault(category, ZERO))));
        return result;
    }

    private void insertCategory(Category category) {
        if (findCategory(category.type(), category.name()) != null) {
            throw new IllegalArgumentException("Категория уже существует: " + category.name());
        }
        categories.add(category);
    }

    private Category requireCategory(Type type, String name) {
        Category category = findCategory(type, name == null ? null : name.strip());
        if (category == null) {
            throw new IllegalArgumentException("Категория не найдена: " + name);
        }
        return category;
    }

    private Category findCategory(Type type, String name) {
        return categories.stream().filter(category -> category.type() == type && category.name().equalsIgnoreCase(name))
                .findFirst().orElse(null);
    }

    private static boolean inPeriod(LocalDate date, LocalDate from, LocalDate to) {
        return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to));
    }

    private static boolean isTransfer(Category category) {
        return category.name().equalsIgnoreCase(TRANSFERS);
    }

    private static void requireEditable(Category category) {
        if (isTransfer(category)) {
            throw new IllegalArgumentException("Категория «Переводы» заполняется командой transfer.");
        }
    }
}
