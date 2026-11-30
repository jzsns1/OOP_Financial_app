package finance.cli;

import finance.core.FinanceService;
import finance.core.Wallet;
import finance.infra.WalletFiles;

import java.io.BufferedReader;
import java.io.Console;
import java.io.EOFException;
import java.io.IOException;
import java.io.PrintWriter;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

final class ConsoleApp {
    private static final String HELP = """
            Аккаунт
              register <логин>                               Создать аккаунт
              login <логин>                                  Войти
              logout                                         Выйти из аккаунта
            Кошелёк
              categories                                     Список категорий
              category add <income|expense> <название>       Создать категорию
              category rename <income|expense> <старое> <новое>
              category delete <income|expense> <название>    Удалить пустую категорию
              income <категория> <сумма> [дата]              Добавить доход
              expense <категория> <сумма> [дата]             Добавить расход
              operations                                     История операций
              budget set <категория> <лимит>                 Задать или изменить бюджет
              budget remove <категория>                      Снять лимит
              transfer <логин> <сумма> [дата]                Перевести другому пользователю
            Отчёты и данные
              report [--from <дата>] [--to <дата>] [--category <категория>]... [--file <путь>]
              export <путь.json>                             Выгрузить кошелёк
              import <путь.json> replace                     Заменить кошелёк снимком
              help                                           Показать справку
              exit                                           Сохранить данные и закрыть приложение
            Формат даты — ГГГГ-ММ-ДД, без даты используется сегодня.
            Пример: expense "Коммунальные услуги" 3000,50 2026-11-30
            Пример: report --category "Коммунальные услуги" --category Такси
            """;

    private final FinanceService finance;
    private final BufferedReader input;
    private final PrintWriter output;
    private final Console console;
    private final Clock clock;

    ConsoleApp(FinanceService finance, BufferedReader input, PrintWriter output, Console console, Clock clock) {
        this.finance = finance;
        this.input = input;
        this.output = output;
        this.console = console;
        this.clock = clock;
    }

    void run() throws IOException {
        output.println("Личные финансы. Введите help, чтобы увидеть команды.");
        while (true) {
            if (console != null) {
                output.print(finance.currentLogin() == null ? "> " : finance.currentLogin() + "> ");
                output.flush();
            }
            String line = input.readLine();
            if (line == null) {
                break;
            }
            try {
                List<String> args = CommandLine.tokenize(line);
                if (!args.isEmpty() && execute(args)) {
                    return;
                }
            } catch (EOFException endOfInput) {
                break;
            } catch (IllegalArgumentException | IOException exception) {
                output.println("Ошибка: " + exception.getMessage());
            }
        }
        save();
    }

    private boolean execute(List<String> args) throws IOException {
        String command = args.get(0);
        switch (command) {
            case "register", "login" -> authenticate(args, command);
            case "logout" -> {
                expect(args, 1, "logout");
                finance.logout();
                output.println("Вы вышли из аккаунта.");
            }
            case "help" -> {
                expect(args, 1, "help");
                output.print(HELP);
                output.flush();
            }
            case "exit" -> {
                expect(args, 1, "exit");
                save();
                return true;
            }
            case "category" -> category(finance.wallet(), args);
            case "categories" -> categories(finance.wallet(), args);
            case "income", "expense" -> operation(finance.wallet(), args, type(command));
            case "operations" -> operations(finance.wallet(), args);
            case "budget" -> budget(finance.wallet(), args);
            case "transfer" -> {
                LocalDate date = operationDate(args, "transfer <логин> <сумма> [дата]");
                finance.transfer(args.get(1), args.get(2), date);
                output.println("Перевод выполнен.");
                alerts(finance.wallet());
            }
            case "report" -> report(finance.wallet(), args);
            case "export" -> {
                expect(args, 2, "export <путь.json>");
                WalletFiles.exportSnapshot(CommandLine.path(args.get(1)), finance.wallet().snapshot());
                output.println("Снимок записан: " + args.get(1));
            }
            case "import" -> {
                finance.wallet();
                expect(args, 3, "import <путь.json> replace");
                if (!args.get(2).equals("replace")) {
                    throw new IllegalArgumentException("Для замены кошелька укажите replace.");
                }
                finance.replaceWallet(WalletFiles.importSnapshot(CommandLine.path(args.get(1))));
                output.println("Снимок загружен.");
                alerts(finance.wallet());
            }
            default -> throw new IllegalArgumentException("Неизвестная команда. Введите help.");
        }
        return false;
    }

    private void authenticate(List<String> args, String command) throws IOException {
        expect(args, 2, command + " <логин>");
        output.print("Пароль: ");
        output.flush();
        char[] password;
        if (console != null) {
            password = console.readPassword();
        } else {
            String line = input.readLine();
            password = line == null ? null : line.toCharArray();
            output.println();
        }
        if (password == null) {
            throw new EOFException();
        }
        try {
            if (command.equals("register")) {
                finance.register(args.get(1), password);
                output.println("Аккаунт создан. Войдите командой login " + args.get(1));
            } else {
                finance.login(args.get(1), password);
                output.println("Вы вошли как " + finance.currentLogin());
                alerts(finance.wallet());
            }
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private void category(Wallet wallet, List<String> args) {
        String usage = "category <add|rename|delete> <income|expense> <название> [новое название]";
        if (args.size() < 2) {
            throw usage(usage);
        }
        switch (args.get(1)) {
            case "add" -> {
                expect(args, 4, usage);
                wallet.addCategory(type(args.get(2)), args.get(3));
                output.println("Категория создана.");
            }
            case "rename" -> {
                expect(args, 5, usage);
                wallet.renameCategory(type(args.get(2)), args.get(3), args.get(4));
                output.println("Категория переименована.");
            }
            case "delete" -> {
                expect(args, 4, usage);
                wallet.removeCategory(type(args.get(2)), args.get(3));
                output.println("Категория удалена.");
            }
            default -> throw usage(usage);
        }
    }

    private void budget(Wallet wallet, List<String> args) {
        String usage = "budget set <категория> <лимит> | budget remove <категория>";
        if (args.size() < 2) {
            throw usage(usage);
        }
        switch (args.get(1)) {
            case "set" -> {
                expect(args, 4, usage);
                wallet.setBudget(args.get(2), args.get(3));
                output.println("Бюджет установлен.");
                alerts(wallet);
            }
            case "remove" -> {
                expect(args, 3, usage);
                wallet.removeBudget(args.get(2));
                output.println("Бюджет удалён.");
            }
            default -> throw usage(usage);
        }
    }

    private void operation(Wallet wallet, List<String> args, Wallet.Type type) {
        LocalDate date = operationDate(args, args.get(0) + " <категория> <сумма> [дата]");
        wallet.addOperation(type, args.get(1), args.get(2), date);
        output.println("Операция добавлена.");
        alerts(wallet);
    }

    private void report(Wallet wallet, List<String> args) throws IOException {
        var options = CommandLine.reportOptions(args);
        String text = TextReport.render(wallet.report(options.from(), options.to(), options.categories()), options);
        if (options.output() == null) {
            output.print(text);
            output.flush();
        } else {
            WalletFiles.writeNew(options.output(), text);
            output.println("Отчёт записан: " + options.output());
        }
    }

    private void categories(Wallet wallet, List<String> args) {
        expect(args, 1, "categories");
        var rows = wallet.snapshot().categories().stream()
                .map(category -> List.of(TextReport.typeName(category.type()), category.name())).toList();
        printTable(List.of("Тип", "Категория"), rows, "Категорий нет. Создайте категорию командой category add.");
    }

    private void operations(Wallet wallet, List<String> args) {
        expect(args, 1, "operations");
        var rows = wallet.snapshot().operations().stream()
                .map(operation -> List.of(operation.date().toString(), TextReport.typeName(operation.category().type()),
                        operation.category().name(), operation.amount().toPlainString(),
                        operation.counterparty() == null ? "—" : operation.counterparty())).toList();
        printTable(List.of("Дата", "Тип", "Категория", "Сумма", "Контрагент"), rows, "Операций нет.");
    }

    private void printTable(List<String> headers, List<List<String>> rows, String emptyText) {
        if (rows.isEmpty()) {
            output.println(emptyText);
        } else {
            output.print(TextReport.table(headers, rows));
            output.flush();
        }
    }

    private void alerts(Wallet wallet) {
        wallet.alerts().forEach(message -> output.println("Внимание: " + message));
    }

    private void save() throws IOException {
        finance.save();
        output.println("Данные сохранены. До свидания!");
    }

    private LocalDate operationDate(List<String> args, String usage) {
        return switch (args.size()) {
            case 3 -> LocalDate.now(clock);
            case 4 -> CommandLine.date(args.get(3));
            default -> throw usage(usage);
        };
    }

    private static Wallet.Type type(String value) {
        return switch (value) {
            case "income" -> Wallet.Type.INCOME;
            case "expense" -> Wallet.Type.EXPENSE;
            default -> throw new IllegalArgumentException("Тип категории должен быть income или expense.");
        };
    }

    private static void expect(List<String> args, int size, String example) {
        if (args.size() != size) {
            throw usage(example);
        }
    }

    private static IllegalArgumentException usage(String example) {
        return new IllegalArgumentException("Формат команды: " + example);
    }
}
