package finance.core;

import java.io.IOException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class FinanceService {
    private static final Pattern LOGIN = Pattern.compile("[a-zA-Z0-9_-]{3,32}");

    private final FinanceRepository repository;
    private final Map<String, String> credentials;
    private final Map<String, Wallet> wallets = new LinkedHashMap<>();
    private String currentLogin;

    public FinanceService(FinanceRepository repository) throws IOException {
        this.repository = repository;
        credentials = new LinkedHashMap<>(repository.credentials());
    }

    public void register(String login, char[] password) {
        validateLogin(login);
        if (credentials.containsKey(login)) {
            throw new IllegalArgumentException("Этот логин уже занят.");
        }
        credentials.put(login, Passwords.hash(password));
        wallets.put(login, new Wallet());
    }

    public void login(String login, char[] password) throws IOException {
        if (currentLogin != null) {
            throw new IllegalArgumentException("Сначала выйдите из текущего аккаунта командой logout.");
        }
        String stored = credentials.get(login);
        if (stored == null || !Passwords.matches(password, stored)) {
            throw new IllegalArgumentException("Неверный логин или пароль.");
        }
        loadWallet(login);
        currentLogin = login;
    }

    public void logout() {
        wallet();
        currentLogin = null;
    }

    public String currentLogin() {
        return currentLogin;
    }

    public Wallet wallet() {
        if (currentLogin == null) {
            throw new IllegalArgumentException("Войдите в аккаунт командой login.");
        }
        return wallets.get(currentLogin);
    }

    public void transfer(String recipient, String value, LocalDate date) throws IOException {
        Wallet sender = wallet();
        if (currentLogin.equals(recipient)) {
            throw new IllegalArgumentException("Нельзя перевести средства самому себе.");
        }
        if (!credentials.containsKey(recipient)) {
            throw new IllegalArgumentException("Получатель не найден: " + recipient);
        }
        var amount = Wallet.parseAmount(value);
        if (sender.balance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Недостаточно средств для перевода.");
        }

        Wallet destination = loadWallet(recipient);
        sender.addTransfer(Wallet.Type.EXPENSE, amount, date, recipient);
        destination.addTransfer(Wallet.Type.INCOME, amount, date, currentLogin);
    }

    public void replaceWallet(Wallet.Snapshot snapshot) {
        wallet();
        wallets.put(currentLogin, Wallet.restore(snapshot));
    }

    public void save() throws IOException {
        Map<String, Wallet.Snapshot> snapshots = new LinkedHashMap<>();
        wallets.forEach((login, wallet) -> snapshots.put(login, wallet.snapshot()));
        repository.save(Map.copyOf(credentials), snapshots);
    }

    static void validateLogin(String login) {
        if (login == null || !LOGIN.matcher(login).matches()) {
            throw new IllegalArgumentException("Логин должен содержать от 3 до 32 латинских букв, цифр, дефисов или подчёркиваний.");
        }
    }

    private Wallet loadWallet(String login) throws IOException {
        Wallet wallet = wallets.get(login);
        if (wallet == null) {
            wallet = Wallet.restore(repository.loadWallet(login));
            wallets.put(login, wallet);
        }
        return wallet;
    }
}
