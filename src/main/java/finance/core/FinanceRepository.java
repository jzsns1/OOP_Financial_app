package finance.core;

import java.io.IOException;
import java.util.Map;

public interface FinanceRepository {
    Map<String, String> credentials() throws IOException;

    Wallet.Snapshot loadWallet(String login) throws IOException;

    void save(Map<String, String> credentials, Map<String, Wallet.Snapshot> wallets) throws IOException;
}
