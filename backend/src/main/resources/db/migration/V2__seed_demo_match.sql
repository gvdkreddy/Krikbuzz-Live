-- Seed fictional T20 match "demo": Deccan Comets vs Coastal Strikers

INSERT INTO teams (id, name, short_name, primary_color) VALUES
    ('dcc', 'Deccan Comets', 'DCC', '#10b981'),
    ('cst', 'Coastal Strikers', 'CST', '#f59e0b');

-- Deccan Comets (11 fictional players)
INSERT INTO players (team_id, name, role, batting_order, bowling_style) VALUES
    ('dcc', 'Arjun Deshmukh', 'Batter', 1, NULL),
    ('dcc', 'Karthikeya Rao', 'Wicketkeeper', 2, NULL),
    ('dcc', 'Rohan Kulkarni', 'Batter', 3, 'Right-arm offbreak'),
    ('dcc', 'Nikhil Varma', 'Batter', 4, NULL),
    ('dcc', 'Siddharth Menon', 'All-rounder', 5, 'Right-arm medium'),
    ('dcc', 'Farhan Qureshi', 'All-rounder', 6, 'Left-arm orthodox'),
    ('dcc', 'Devendra Joshi', 'Bowler', 7, 'Right-arm fast'),
    ('dcc', 'Pranav Nair', 'Bowler', 8, 'Left-arm fast-medium'),
    ('dcc', 'Tarun Reddy', 'Bowler', 9, 'Right-arm legbreak'),
    ('dcc', 'Imran Siddiqui', 'Bowler', 10, 'Right-arm fast-medium'),
    ('dcc', 'Harish Gowda', 'Bowler', 11, 'Left-arm wrist spin');

-- Coastal Strikers (11 fictional players)
INSERT INTO players (team_id, name, role, batting_order, bowling_style) VALUES
    ('cst', 'Vikram Shetty', 'Batter', 1, NULL),
    ('cst', 'Anirudh Pillai', 'Batter', 2, 'Right-arm offbreak'),
    ('cst', 'Kiran Hegde', 'Wicketkeeper', 3, NULL),
    ('cst', 'Sameer Kamath', 'Batter', 4, NULL),
    ('cst', 'Raghavendra Pai', 'All-rounder', 5, 'Right-arm fast-medium'),
    ('cst', 'Deepak Salvi', 'All-rounder', 6, 'Left-arm orthodox'),
    ('cst', 'Aditya Sawant', 'Bowler', 7, 'Right-arm fast'),
    ('cst', 'Manoj Prabhu', 'Bowler', 8, 'Right-arm legbreak'),
    ('cst', 'Zaid Merchant', 'Bowler', 9, 'Left-arm fast'),
    ('cst', 'Suresh Shenoy', 'Bowler', 10, 'Right-arm medium-fast'),
    ('cst', 'Vivek Bhandari', 'Bowler', 11, 'Right-arm offbreak');

INSERT INTO matches (id, title, team_home_id, team_away_id, venue, overs_limit, status, current_game_no) VALUES
    ('demo', 'Deccan Comets vs Coastal Strikers', 'dcc', 'cst', 'Harbourview Floodlight Arena', 20, 'LIVE', 1);

INSERT INTO games (match_id, game_no, batting_first_team_id, status) VALUES
    ('demo', 1, 'dcc', 'LIVE');
