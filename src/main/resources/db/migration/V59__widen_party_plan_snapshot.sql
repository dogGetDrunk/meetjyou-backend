-- The completion snapshot holds every marker with its store summary: up to 200 markers outgrow TEXT (64 KB).
ALTER TABLE party MODIFY COLUMN plan_snapshot MEDIUMTEXT NULL;
