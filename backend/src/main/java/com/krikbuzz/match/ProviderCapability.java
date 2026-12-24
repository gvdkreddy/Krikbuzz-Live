package com.krikbuzz.match;

/**
 * Explicit capabilities declared by each cricket data provider on its FREE tier.
 * Routing strictly enforces that a provider is NEVER called for a capability
 * that requires a paid plan or is unsupported by the provider.
 */
public enum ProviderCapability {
    FIXTURES,
    LIVE_MATCH_LIST,
    LIVE_SCORE,
    LIVE_MATCH_STATE,
    BALL_BY_BALL,
    SCORECARD,
    HISTORICAL_RESULTS,
    PLAYER_PROFILE,
    PLAYER_STATISTICS,
    TEAM_STATISTICS,
    SERIES_INFORMATION,
    STANDINGS
}
