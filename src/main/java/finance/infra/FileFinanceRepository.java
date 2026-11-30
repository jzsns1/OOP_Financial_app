package finance.infra;

import finance.core.FinanceRepository;
import finance.core.Wallet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

public final class FileFinanceRepository implements FinanceRepository {
    private final Path file;

    public FileFinanceRepository(Path file) {
        this.file = file.toAbsolutePath().normalize();
    }

    @Override
    public Map<String, String> credentials() throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        readState().accounts().forEach((login, account) -> result.put(login, account.passwordHash()));
        return result;
    }

    @Override
    public Wallet.Snapshot loadWallet(String login) throws IOException {
        Account account = readState().accounts().get(login);
        if (account == null) {
            throw new IOException("Кошелёк пользователя " + login + " отсутствует в файле данных.");
        }
        return account.wallet();
    }

    @Override
    public void save(Map<String, String> credentials, Map<String, Wallet.Snapshot> wallets) throws IOException {
        Map<String, Account> accounts = new LinkedHashMap<>(readState().accounts());
        wallets.forEach((login, wallet) -> accounts.put(login, new Account(credentials.get(login), wallet)));
        State state = new State(JsonFiles.VERSION, accounts);
        Path temporary = Files.createTempFile(file.getParent(), "finance-", ".tmp");
        try {
            Files.writeString(temporary, JsonFiles.text(state));
            Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private State readState() throws IOException {
        if (Files.notExists(file)) {
            return new State(JsonFiles.VERSION, Map.of());
        }
        State state = JsonFiles.read(file, State.class);
        if (state.version() != JsonFiles.VERSION || state.accounts() == null
                || state.accounts().values().stream().anyMatch(account -> account == null
                    || account.passwordHash() == null || account.wallet() == null)) {
            throw new IOException("Некорректная структура или версия файла " + file);
        }
        return state;
    }

    private record State(int version, Map<String, Account> accounts) {}

    private record Account(String passwordHash, Wallet.Snapshot wallet) {}
}
