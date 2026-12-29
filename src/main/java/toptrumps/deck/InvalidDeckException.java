package toptrumps.deck;

import java.util.List;

/** A deck file that can't be used, with everything found wrong with it. Shown to the person uploading it. */
public class InvalidDeckException extends RuntimeException {

    private final List<String> problems;

    public InvalidDeckException(List<String> problems) {
        super("That deck can't be used");
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
