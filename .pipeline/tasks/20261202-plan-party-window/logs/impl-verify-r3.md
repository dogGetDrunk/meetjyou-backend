No defects found.

## Follow-ups
- The fix diff only changes test code: two dockerTest constructor calls now match the current `PlanService` (`src/main/java/com/dogGetDrunk/meetjyou/plan/PlanService.kt:31`) and `MarkerService` (`src/main/java/com/dogGetDrunk/meetjyou/plan/MarkerService.kt:15`) signatures. This run is read-only, so I did not run `./gradlew dockerTest` and have no output showing these files compile.
