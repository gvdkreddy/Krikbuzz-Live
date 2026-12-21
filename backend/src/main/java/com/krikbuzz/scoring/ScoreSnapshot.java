package com.krikbuzz.scoring;

public record ScoreSnapshot(
        int runs,
        int wickets,
        String overs,
        double runRate,
        Integer target,
        Double requiredRunRate
) {}
