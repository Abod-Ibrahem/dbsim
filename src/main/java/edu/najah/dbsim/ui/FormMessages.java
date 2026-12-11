package edu.najah.dbsim.ui;

import edu.najah.dbsim.service.Errors;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.scene.control.Label;

/** Shows the errors of a form under it, instead of in a new window. */
final class FormMessages {

    private record Result<T>(T value, RuntimeException error) {
    }

    private FormMessages() {
    }

    static <T> void run(AppContext app, Label message, Supplier<T> work, Consumer<T> done, Runnable afterError) {
        app.background(() -> {
            try {
                return new Result<>(work.get(), null);
            } catch (RuntimeException e) {
                return new Result<T>(null, e);
            }
        }, result -> {
            if (result.error() == null) {
                done.accept(result.value());
            } else {
                message.setText(Errors.message(result.error()));
                afterError.run();
            }
        }, () -> { });
    }
}
