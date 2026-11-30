package finance.cli;

import finance.core.Wallet;

import java.util.Arrays;
import java.util.List;

final class TextReport {
    private TextReport() {}

    static String render(Wallet.Report report, CommandLine.ReportOptions options) {
        var result = new StringBuilder();
        if (options.from() != null || options.to() != null) {
            result.append("Период: ").append(options.from() == null ? "с начала" : options.from())
                    .append(" — ").append(options.to() == null ? "без верхней границы" : options.to())
                    .append(System.lineSeparator());
        }
        result.append("Общий доход: ").append(report.income().toPlainString()).append(System.lineSeparator())
                .append("Общие расходы: ").append(report.expense().toPlainString()).append(System.lineSeparator())
                .append("Баланс выборки: ").append(report.balance().toPlainString()).append(System.lineSeparator());
        if (report.operationCount() == 0) {
            result.append("За выбранный период и категории операций нет.").append(System.lineSeparator());
        }

        if (!report.totals().isEmpty()) {
            result.append(System.lineSeparator()).append(table(List.of("Тип", "Категория", "Сумма"),
                    report.totals().entrySet().stream().map(entry -> List.of(typeName(entry.getKey().type()),
                            entry.getKey().name(), entry.getValue().toPlainString())).toList()));
        }
        if (!report.budgets().isEmpty()) {
            result.append(System.lineSeparator()).append("Бюджеты за всё время").append(System.lineSeparator())
                    .append(table(List.of("Категория", "Лимит", "Потрачено", "Остаток"),
                            report.budgets().entrySet().stream().map(entry -> List.of(entry.getKey(),
                                    entry.getValue().limit().toPlainString(), entry.getValue().spent().toPlainString(),
                                    entry.getValue().remaining().toPlainString())).toList()));
        } else {
            result.append("Для выбранных категорий бюджеты не заданы.").append(System.lineSeparator());
        }
        return result.toString();
    }

    static String typeName(Wallet.Type type) {
        return type == Wallet.Type.INCOME ? "Доход" : "Расход";
    }

    static String table(List<String> headers, List<List<String>> rows) {
        int[] widths = headers.stream().mapToInt(String::length).toArray();
        for (List<String> row : rows) {
            for (int index = 0; index < widths.length; index++) {
                widths[index] = Math.max(widths[index], row.get(index).length());
            }
        }
        StringBuilder output = new StringBuilder();
        appendRow(output, headers, widths);
        output.append(String.join("-+-", Arrays.stream(widths).mapToObj(width -> "-".repeat(width)).toList()))
                .append(System.lineSeparator());
        for (List<String> row : rows) {
            appendRow(output, row, widths);
        }
        return output.toString();
    }

    private static void appendRow(StringBuilder result, List<String> row, int[] widths) {
        for (int index = 0; index < widths.length; index++) {
            String cell = row.get(index);
            result.append(cell);
            if (index < widths.length - 1) {
                result.append(" ".repeat(widths[index] - cell.length())).append(" | ");
            }
        }
        result.append(System.lineSeparator());
    }
}
