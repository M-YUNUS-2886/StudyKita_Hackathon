package practice;

/** A flashcard: the front shows the meaning, the back shows the term. Both come from the teacher's slides. */
public class Flashcard {
    private final String term;
    private final String meaning;

    public Flashcard(String term, String meaning) {
        this.term = term;
        this.meaning = meaning;
    }

    public String getTerm() { return term; }
    public String getMeaning() { return meaning; }
}
