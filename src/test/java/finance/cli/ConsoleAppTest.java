package finance.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class ConsoleAppTest {
    @TempDir Path directory;

    @Test
    void requiresAuthorizationAndHandlesBadCommands() throws Exception {
        String output = run("""
                report
                unknown
                help
                exit
                """);
        assertTrue(output.contains("Войдите"));
        assertTrue(output.contains("Неизвестная команда"));
        assertTrue(output.contains("transfer"));
    }

    @Test
    void savesOnExitAndRestoresOnLoginAfterRestart() throws Exception {
        run("""
                register alice
                secure123
                login alice
                secure123
                category add expense "Коммунальные услуги"
                budget set "Коммунальные услуги" 10
                expense "Коммунальные услуги" 12
                exit
                """);
        String output = run("""
                login alice
                wrongpass
                login alice
                secure123
                report
                """);
        assertTrue(output.contains("Неверный логин или пароль"));
        assertTrue(output.contains("12.00"));
        assertTrue(output.contains("-2.00"));
        assertFalse(Files.readString(directory.resolve("data/state.json")).contains("secure123"));
    }

    @Test
    void storesBothTransferEntriesAndKeepsWalletsSeparate() throws Exception {
        run("""
                register alice
                secure123
                register bob
                secure456
                login alice
                secure123
                category add income Salary
                income Salary 100
                transfer bob 25
                report
                exit
                """);
        String recipient = run("login bob\nsecure456\nreport\noperations\nexit\n");
        String sender = run("login alice\nsecure123\nreport\noperations\nexit\n");
        assertTrue(recipient.contains("25.00"));
        assertTrue(recipient.contains("alice"));
        assertFalse(recipient.contains("Salary"));
        assertTrue(sender.contains("75.00"));
        assertTrue(sender.contains("bob"));
    }

    @Test
    void rejectsTransferAboveBalanceWithoutChangingEitherWallet() throws Exception {
        String output = run("""
                register alice
                secure123
                register bob
                secure456
                login alice
                secure123
                transfer bob 90
                operations
                logout
                login bob
                secure456
                operations
                exit
                """);
        assertTrue(output.contains("Недостаточно средств"));
        assertEquals(2, output.lines().filter(line -> line.contains("Операций нет")).count());
    }

    @Test
    void restoresSnapshotAndWritesTextReport() throws Exception {
        Path snapshot = directory.resolve("wallet export.json");
        Path report = directory.resolve("report.txt");
        String output = run("""
                register alice
                secure123
                login alice
                secure123
                category add income Salary
                income Salary 50
                export "%s"
                income Salary 10
                import "%s" replace
                report --file "%s"
                exit
                """.formatted(snapshot, snapshot, report));
        assertFalse(output.contains("Ошибка"));
        assertTrue(Files.readString(report).contains("50.00"));
        assertFalse(Files.readString(report).contains("60.00"));
        assertFalse(Files.readString(snapshot).contains("secure123"));
    }

    @Test
    void rejectsInvalidSnapshotWithoutReplacingCurrentWallet() throws Exception {
        Path snapshot = directory.resolve("broken.json");
        Files.writeString(snapshot, "{\"version\":1,\"wallet\":{}}");
        String output = run("""
                register alice
                secure123
                login alice
                secure123
                category add income Salary
                income Salary 50
                import "%s" replace
                report
                exit
                """.formatted(snapshot));
        assertTrue(output.contains("Ошибка"));
        assertTrue(output.contains("50.00"));
    }

    @Test
    void detectsBudgetOverrunAndNegativeBalanceImmediately() throws Exception {
        String output = run("""
                register alice
                secure123
                login alice
                secure123
                category add expense Food
                budget set Food 10
                expense Food 12
                exit
                """);
        assertTrue(output.contains("Лимит превышен"));
        assertTrue(output.contains("Расходы превысили доходы"));
    }

    @Test
    void retainsUnsavedChangesWhenUserLogsOutAndBackIn() throws Exception {
        String output = run("""
                register alice
                secure123
                login alice
                secure123
                category add income Salary
                income Salary 5
                logout
                login alice
                secure123
                report
                exit
                """);
        assertTrue(output.contains("5.00"));
    }

    private String run(String input) throws Exception {
        var output = new StringWriter();
        Main.run(directory.resolve("data"), new BufferedReader(new StringReader(input)),
                new PrintWriter(output, true), null, Clock.fixed(Instant.parse("2026-11-30T12:00:00Z"), ZoneOffset.UTC));
        return output.toString();
    }
}
