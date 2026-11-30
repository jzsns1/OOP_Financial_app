package finance.infra;

import finance.core.Wallet;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

public final class WalletFiles {
    private WalletFiles() {}

    public static void exportSnapshot(Path path, Wallet.Snapshot snapshot) throws IOException {
        writeNew(path, JsonFiles.text(new SnapshotFile(JsonFiles.VERSION, snapshot)));
    }

    public static Wallet.Snapshot importSnapshot(Path path) throws IOException {
        SnapshotFile file = JsonFiles.read(path, SnapshotFile.class);
        if (file.version() != JsonFiles.VERSION || file.wallet() == null) {
            throw new IOException("Файл не содержит снимок кошелька поддерживаемой версии.");
        }
        return file.wallet();
    }

    public static void writeNew(Path path, String text) throws IOException {
        try {
            Files.writeString(path, text, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (java.nio.file.FileAlreadyExistsException exception) {
            throw new IOException("Файл уже существует: " + path, exception);
        }
    }

    private record SnapshotFile(int version, Wallet.Snapshot wallet) {}
}
