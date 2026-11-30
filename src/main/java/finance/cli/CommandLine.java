package finance.cli;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class CommandLine {
    private static final Pattern ARGUMENT = Pattern.compile("\"(?:\"\"|[^\"])*\"|[^\\s\"]+");

    private CommandLine() {}

    record ReportOptions(LocalDate from, LocalDate to, List<String> categories, Path output) {}

    static List<String> tokenize(String line) {
        List<String> arguments = new ArrayList<>();
        String command = line.strip();
        var matcher = ARGUMENT.matcher(command);
        int position = 0;
        while (matcher.find()) {
            if (!command.substring(position, matcher.start()).isBlank()
                    || (position != 0 && position == matcher.start())) {
                throw invalidQuotation();
            }
            String token = matcher.group();
            arguments.add(token.startsWith("\"")
                    ? token.substring(1, token.length() - 1).replace("\"\"", "\"") : token);
            position = matcher.end();
        }
        if (!command.substring(position).isBlank()) {
            throw invalidQuotation();
        }
        return arguments;
    }

    static ReportOptions reportOptions(List<String> args) {
        LocalDate from = null;
        LocalDate to = null;
        Path output = null;
        List<String> categories = new ArrayList<>();
        for (int index = 1; index < args.size(); index += 2) {
            String flag = args.get(index);
            if (index + 1 == args.size()) {
                throw new IllegalArgumentException("Укажите значение для " + flag);
            }
            String value = args.get(index + 1);
            switch (flag) {
                case "--from" -> {
                    rejectDuplicate(from, flag);
                    from = date(value);
                }
                case "--to" -> {
                    rejectDuplicate(to, flag);
                    to = date(value);
                }
                case "--category" -> categories.add(value.strip());
                case "--file" -> {
                    rejectDuplicate(output, flag);
                    output = path(value);
                }
                default -> throw new IllegalArgumentException("Неизвестный параметр отчёта: " + flag);
            }
        }
        return new ReportOptions(from, to, List.copyOf(categories), output);
    }

    static LocalDate date(String value) {
        if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            throw new IllegalArgumentException("Укажите дату в формате ГГГГ-ММ-ДД.");
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException exception) {
            throw new IllegalArgumentException("Такой даты нет: " + value);
        }
    }

    static Path path(String value) {
        if (value.isBlank()) {
            throw new IllegalArgumentException("Укажите путь к файлу.");
        }
        return Path.of(value);
    }

    private static void rejectDuplicate(Object firstValue, String flag) {
        if (firstValue != null) {
            throw new IllegalArgumentException("Параметр " + flag + " указан дважды.");
        }
    }

    private static IllegalArgumentException invalidQuotation() {
        return new IllegalArgumentException("Заключайте аргументы с пробелами в двойные кавычки и разделяйте аргументы пробелом.");
    }
}
