package finance.cli;

import finance.core.FinanceService;
import finance.infra.FileFinanceRepository;

import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.channels.FileChannel;
import java.nio.channels.OverlappingFileLockException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        Console console = System.console();
        var input = new BufferedReader(console == null
                ? new InputStreamReader(System.in, StandardCharsets.UTF_8) : console.reader());
        var output = console == null ? new PrintWriter(System.out, true, StandardCharsets.UTF_8) : console.writer();
        try {
            Path directory = switch (args.length) {
                case 0 -> Path.of(".finance-data");
                case 2 -> {
                    if (!args[0].equals("--data-dir") || args[1].isBlank()) {
                        throw new IllegalArgumentException("Запуск: java -jar financial-app.jar [--data-dir <папка>]");
                    }
                    yield Path.of(args[1]);
                }
                default -> throw new IllegalArgumentException("Запуск: java -jar financial-app.jar [--data-dir <папка>]");
            };
            run(directory, input, output, console, Clock.systemDefaultZone());
        } catch (IOException | IllegalArgumentException exception) {
            output.println("Ошибка: " + exception.getMessage());
            System.exit(1);
        }
    }

    static void run(Path directory, BufferedReader input, PrintWriter output, Console console, Clock clock)
            throws IOException {
        Files.createDirectories(directory);
        try (var channel = FileChannel.open(directory.resolve("state.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var lock = channel.tryLock()) {
            if (lock == null) {
                throw new IOException("Данные уже открыты в другом экземпляре приложения.");
            }
            var repository = new FileFinanceRepository(directory.resolve("state.json"));
            new ConsoleApp(new FinanceService(repository), input, output, console, clock).run();
        } catch (OverlappingFileLockException exception) {
            throw new IOException("Данные уже открыты в другом экземпляре приложения.", exception);
        }
    }
}
