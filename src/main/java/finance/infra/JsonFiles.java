package finance.infra;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import com.google.gson.Strictness;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

final class JsonFiles {
    static final int VERSION = 1;
    private static final Gson GSON = new GsonBuilder()
            .setStrictness(Strictness.STRICT)
            .setPrettyPrinting()
            .registerTypeAdapter(LocalDate.class, (JsonSerializer<LocalDate>) (date, type, context) ->
                    new JsonPrimitive(date.toString()))
            .registerTypeAdapter(LocalDate.class, (JsonDeserializer<LocalDate>) (json, type, context) ->
                    LocalDate.parse(json.getAsString()))
            .create();

    private JsonFiles() {}

    static <T> T read(Path path, Class<T> type) throws IOException {
        try (var reader = Files.newBufferedReader(path)) {
            T value = GSON.fromJson(reader, type);
            if (value == null) {
                throw new IllegalArgumentException("Пустой файл.");
            }
            return value;
        } catch (RuntimeException exception) {
            throw new IOException("Некорректные данные JSON в файле " + path, exception);
        }
    }

    static String text(Object value) {
        return GSON.toJson(value) + System.lineSeparator();
    }
}
