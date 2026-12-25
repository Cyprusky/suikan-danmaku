package me.svepisode.floatdm;

/** Live public catalog and comment smoke test. Never read filenames from the command line. */
public final class RealMatch {
    private static void check(String title, int season, int episode, boolean allowAmbiguity) throws Exception {
        String sample = "《" + title + "》 - " + Timeline.id(season, episode) + " - 样例";
        AutoMatch.Clue clue = new AutoMatch.Clue(sample, "", 0);
        if (!title.equals(clue.title) || clue.season != season || clue.episode != episode)
            throw new AssertionError("Unexpected sample metadata");
        try {
            AutoMatch.Target target = AutoMatch.remote(clue);
            int count = Online.get(target.series.cid(target.s, target.e)).size();
            if (count == 0) throw new AssertionError("Empty comments");
            System.out.println("Matched " + target.series.displayId(target.s, target.e) + ", comments=" + count);
        } catch (AutoMatch.Problem ex) {
            if (!allowAmbiguity || !ex.getMessage().contains("同名")) throw ex;
            System.out.println("Expected manual disambiguation");
        }
    }

    public static void main(String[] ignored) throws Exception {
        check("硅谷", 3, 1, false);
        check("老友记", 3, 4, false);
        check("工作细胞", 1, 1, true);
    }
}
