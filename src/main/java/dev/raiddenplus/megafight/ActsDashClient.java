package dev.raiddenplus.megafight;

/** Client side of the acts that are charges, feints and blows from above. */
final class ActsDashClient {
    private ActsDashClient() {
    }

    static void add() {
        ActsLeapClient.watch("aquajet", "takedown", "drillrun", "flareblitz", "fakeout", "meteormash", "psychocut", "bulletpunch",
                "crabhammer");
    }
}
