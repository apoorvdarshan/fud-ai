import Foundation
import Testing
@testable import calorietracker

struct PostUpdateExperienceTests {
    @Test func hostedOfferDependsOnActiveEntitlementAndPurchasablePlansOnly() {
        #expect(PostUpdatePrompts.shouldOfferHostedUpgrade(hasEntitlement: false, hasPurchasablePlans: true))
        #expect(!PostUpdatePrompts.shouldOfferHostedUpgrade(hasEntitlement: false, hasPurchasablePlans: false))
        #expect(!PostUpdatePrompts.shouldOfferHostedUpgrade(hasEntitlement: true, hasPurchasablePlans: true))
    }

    @Test func theBluetoothScaleIntroductionWaitsItsTurnAndShowsOnce() {
        // The Home shortcuts introduction comes first; one sheet per launch.
        #expect(!PostUpdatePrompts.shouldIntroduceBluetoothScale(seen: false, shortcutIntroStep: 0))
        #expect(!PostUpdatePrompts.shouldIntroduceBluetoothScale(seen: false, shortcutIntroStep: 1))
        #expect(PostUpdatePrompts.shouldIntroduceBluetoothScale(seen: false, shortcutIntroStep: 2))
        #expect(!PostUpdatePrompts.shouldIntroduceBluetoothScale(seen: true, shortcutIntroStep: 2))
    }

    @Test func theMascotInviteIsOnlyForPeopleAlreadySetUpAtLaunch() {
        #expect(!PostUpdatePrompts.shouldInviteToMascotCafe(onboarded: false, seen: false))
        #expect(PostUpdatePrompts.shouldInviteToMascotCafe(onboarded: true, seen: false))
        #expect(!PostUpdatePrompts.shouldInviteToMascotCafe(onboarded: true, seen: true))
        #expect(PostUpdatePrompts.mascotCafeSeenKey == "hasSeenMascotCafeWelcome")
    }

    @Test @MainActor
    func finishingOnboardingMarksEveryIntroSeenButLeavesTheAsksOpen() throws {
        let suite = "PostUpdateExperienceTests.fresh.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }

        PostUpdatePrompts.markAllSeenForFreshInstall(defaults)
        #expect(defaults.integer(forKey: PostUpdatePrompts.shortcutIntroStepKey) == 2)
        for key in [
            PostUpdatePrompts.mascotCafeSeenKey, PostUpdatePrompts.outsideWorkoutsSeenKey,
            PostUpdatePrompts.workoutCaloriesSeenKey, PostUpdatePrompts.bluetoothScaleIntroSeenKey,
            PostUpdatePrompts.plusIntroSeenKey, PostUpdatePrompts.hostedUpsellSeenKey,
            PostUpdatePrompts.meetDeveloperSeenKey, PostUpdatePrompts.whatsNewSeenKey,
        ] {
            #expect(defaults.bool(forKey: key), "\(key)")
        }
        // Their next launch: no invite, and Wrapped may still ask once.
        #expect(!PostUpdatePrompts.shouldInviteToMascotCafe(
            onboarded: true, seen: defaults.bool(forKey: PostUpdatePrompts.mascotCafeSeenKey)
        ))
        #expect(PostUpdatePrompts.asked(defaults).isEmpty)
    }

    @Test @MainActor
    func eachAskIsRememberedOnItsOwnAndNeverReadFromOlderSeenKeys() throws {
        let suite = "PostUpdateExperienceTests.asks.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        #expect(PostUpdatePrompts.followAskedKey == "updateIntro.followAsked")
        #expect(PostUpdatePrompts.supportAskedKey == "updateIntro.supportAsked")

        defaults.set(true, forKey: PostUpdatePrompts.mascotCafeSeenKey)
        defaults.set(2, forKey: PostUpdatePrompts.shortcutIntroStepKey)
        #expect(PostUpdatePrompts.asked(defaults).isEmpty)
        PostUpdatePrompts.markAsked(.follow, defaults)
        #expect(PostUpdatePrompts.asked(defaults) == [.follow])
        #expect(defaults.bool(forKey: "updateIntro.followAsked"))
        PostUpdatePrompts.markAsked(.support, defaults)
        #expect(PostUpdatePrompts.asked(defaults) == [.follow, .support])
        #expect(defaults.bool(forKey: "updateIntro.supportAsked"))
    }

    @Test func theMascotInviteLeavesOutWhatWasAskedAndAlwaysEndsWithRating() {
        #expect(MascotCafeInvite.pagesAfterVideo(asked: []) == [.community, .tips, .rating])
        #expect(MascotCafeInvite.pagesAfterVideo(asked: [.follow]) == [.tips, .rating])
        #expect(MascotCafeInvite.pagesAfterVideo(asked: [.support]) == [.community, .rating])
        #expect(MascotCafeInvite.pagesAfterVideo(asked: [.follow, .support]) == [.rating])
    }

    @Test func theShortcutsIntroductionSkipsItsSecondPageOnlyWhenBothWereAsked() {
        for asked: Set<UpdateAsk> in [[], [.follow], [.support]] {
            #expect(PostUpdatePrompts.settledShortcutStep(0, asked: asked) == 0)
            #expect(PostUpdatePrompts.settledShortcutStep(1, asked: asked) == 1)
        }
        let both: Set<UpdateAsk> = [.follow, .support]
        // The shortcuts themselves are still explained; the page after them is not reached.
        #expect(PostUpdatePrompts.settledShortcutStep(0, asked: both) == 0)
        #expect(PostUpdatePrompts.settledShortcutStep(1, asked: both) == 2)
        #expect(PostUpdatePrompts.settledShortcutStep(2, asked: both) == 2)
        // Stored at step 1 with nothing left: the launch goes on to the next introduction.
        #expect(PostUpdatePrompts.shouldIntroduceBluetoothScale(
            seen: false, shortcutIntroStep: PostUpdatePrompts.settledShortcutStep(1, asked: both)
        ))
    }

    /// Late in the evening, so a workout's time of day never decides whether its day counts.
    private static let outsideWorkoutsNow = Calendar.current.date(
        from: DateComponents(year: 2026, month: 12, day: 22, hour: 23, minute: 30)
    )!

    private static func day(_ daysAgo: Int) -> Date {
        Calendar.current.date(byAdding: .day, value: -daysAgo, to: Calendar.current.startOfDay(for: outsideWorkoutsNow))!
    }

    /// A workout saved with its calculated burn.
    private static func calculated(daysAgo: Int) -> [StrengthWorkoutSession] {
        [StrengthWorkoutSession(
            diaryDate: day(daysAgo), diaryDateKey: StrengthWorkoutDate.key(for: day(daysAgo)),
            startedAt: day(daysAgo), completedAt: day(daysAgo), durationSeconds: 0, exercises: [], caloriesBurned: 200
        )]
    }

    /// An exercise in the diary, never calculated.
    private static func planned(
        daysAgo: Int, reps: String = "", timer: StrengthExerciseTimer? = nil
    ) -> [String: StrengthWorkoutDayPlan] {
        var exercise = StrengthPlannedExercise(item: ExerciseLibraryItem(id: "squat", name: "Squat", category: "strength"))
        exercise.sets = [StrengthPlannedSet(reps: reps)]
        exercise.timer = timer
        let key = StrengthWorkoutDate.key(for: day(daysAgo))
        return [key: StrengthWorkoutDayPlan(dateKey: key, exercises: [exercise])]
    }

    /// The offer for a person who hasn't seen it, with the setting off, unless told otherwise.
    private func outsideWorkoutsOffer(
        seen: Bool = false, settingOn: Bool = false, readable: Bool = true,
        dayPlans: [String: StrengthWorkoutDayPlan] = [:], sessions: [StrengthWorkoutSession] = []
    ) -> PostUpdatePrompts.OutsideWorkoutsOffer {
        PostUpdatePrompts.outsideWorkoutsOffer(
            seen: seen, settingOn: settingOn, workoutsReadable: readable,
            dayPlans: dayPlans, sessions: sessions, now: Self.outsideWorkoutsNow
        )
    }

    @Test func outsideWorkoutsAreOfferedToSomeoneWithNoneHere() {
        #expect(outsideWorkoutsOffer() == .show)
        #expect(outsideWorkoutsOffer(sessions: Self.calculated(daysAgo: 40)) == .show)
        #expect(outsideWorkoutsOffer(dayPlans: Self.planned(daysAgo: 40, reps: "8")) == .show)
        // A plan nobody worked through is not a workout.
        #expect(outsideWorkoutsOffer(dayPlans: Self.planned(daysAgo: 5)) == .show)
        #expect(PostUpdatePrompts.outsideWorkoutsSeenKey == "updateIntro.outsideWorkouts.seen")
    }

    @Test func outsideWorkoutsAreMarkedSeenForWhoeverDoesNotNeedTheOffer() {
        #expect(outsideWorkoutsOffer(settingOn: true) == .markSeen)
        #expect(outsideWorkoutsOffer(settingOn: true, sessions: Self.calculated(daysAgo: 40)) == .markSeen)
        #expect(outsideWorkoutsOffer(sessions: Self.calculated(daysAgo: 5)) == .markSeen)
        // Logged but never calculated: sets with reps, or a saved timer.
        #expect(outsideWorkoutsOffer(dayPlans: Self.planned(daysAgo: 5, reps: "8")) == .markSeen)
        let timer = StrengthExerciseTimer(accumulatedSeconds: 600, savedDurationSeconds: 600)
        #expect(outsideWorkoutsOffer(dayPlans: Self.planned(daysAgo: 5, timer: timer)) == .markSeen)
    }

    @Test func outsideWorkoutsCountTheLast30DaysWithToday() {
        for daysAgo in [0, 29] {
            #expect(outsideWorkoutsOffer(sessions: Self.calculated(daysAgo: daysAgo)) == .markSeen, "\(daysAgo)")
            #expect(outsideWorkoutsOffer(dayPlans: Self.planned(daysAgo: daysAgo, reps: "8")) == .markSeen, "\(daysAgo)")
        }
        #expect(outsideWorkoutsOffer(sessions: Self.calculated(daysAgo: 30)) == .show)
        #expect(outsideWorkoutsOffer(dayPlans: Self.planned(daysAgo: 30, reps: "8")) == .show)
    }

    @Test func outsideWorkoutsAreOfferedOnce() {
        #expect(outsideWorkoutsOffer(seen: true) == .skip)
        #expect(outsideWorkoutsOffer(seen: true, settingOn: true) == .skip)
        #expect(outsideWorkoutsOffer(seen: true, sessions: Self.calculated(daysAgo: 5)) == .skip)
        // Saved workouts that can't be read say nothing about the person: a later launch decides.
        #expect(outsideWorkoutsOffer(readable: false) == .skip)
    }

    @Test func outsideWorkoutsComeBeforeTheOtherIntroductionsAndAloneOnTheirLaunch() {
        func next(_ offer: PostUpdatePrompts.OutsideWorkoutsOffer, step: Int, scaleSeen: Bool) -> PostUpdatePrompts.UpdateIntro {
            PostUpdatePrompts.nextIntro(
                outsideWorkouts: offer, homeDeficitSeen: true, workoutCaloriesSeen: true,
                shortcutIntroStep: step, bluetoothScaleIntroSeen: scaleSeen
            )
        }
        #expect(next(.show, step: 0, scaleSeen: false) == .outsideWorkouts)
        #expect(next(.show, step: 2, scaleSeen: true) == .outsideWorkouts)
        // Nothing to offer, or already seen: the same launch goes on to the others, in their order.
        for offer in [PostUpdatePrompts.OutsideWorkoutsOffer.markSeen, .skip] {
            #expect(next(offer, step: 0, scaleSeen: false) == .shortcuts)
            #expect(next(offer, step: 1, scaleSeen: false) == .shortcuts)
            #expect(next(offer, step: 2, scaleSeen: false) == .bluetoothScale)
            #expect(next(offer, step: 2, scaleSeen: true) == .plus)
        }
    }

    @Test func workoutCaloriesComeAfterTheOutsideWorkoutsOfferAndBeforeTheOthers() {
        func next(_ offer: PostUpdatePrompts.OutsideWorkoutsOffer, seen: Bool, step: Int, scaleSeen: Bool) -> PostUpdatePrompts.UpdateIntro {
            PostUpdatePrompts.nextIntro(
                outsideWorkouts: offer, homeDeficitSeen: true, workoutCaloriesSeen: seen,
                shortcutIntroStep: step, bluetoothScaleIntroSeen: scaleSeen
            )
        }
        #expect(next(.show, seen: false, step: 0, scaleSeen: false) == .outsideWorkouts)
        for offer in [PostUpdatePrompts.OutsideWorkoutsOffer.markSeen, .skip] {
            #expect(next(offer, seen: false, step: 0, scaleSeen: false) == .workoutCalories)
            // Someone who finished every other introduction gets it too, once.
            #expect(next(offer, seen: false, step: 2, scaleSeen: true) == .workoutCalories)
            #expect(next(offer, seen: true, step: 2, scaleSeen: true) == .plus)
        }
    }

    @Test func aNewUserNeverGetsTheWorkoutCaloriesIntroduction() throws {
        let suite = "PostUpdateExperienceTests.workoutCalories.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        func next() -> PostUpdatePrompts.UpdateIntro {
            PostUpdatePrompts.nextIntro(
                outsideWorkouts: .skip, homeDeficitSeen: true,
                workoutCaloriesSeen: defaults.bool(forKey: PostUpdatePrompts.workoutCaloriesSeenKey),
                shortcutIntroStep: 2, bluetoothScaleIntroSeen: true
            )
        }
        #expect(PostUpdatePrompts.workoutCaloriesSeenKey == "updateIntro.workoutCalories.seen")
        #expect(next() == .workoutCalories)
        PostUpdatePrompts.markAllSeenForFreshInstall(defaults)
        #expect(next() == .plus)
    }

    @Test func theDeficitChoiceComesFirstAndOnce() throws {
        let suite = "PostUpdateExperienceTests.homeDeficit"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        func next(_ offer: PostUpdatePrompts.OutsideWorkoutsOffer = .skip) -> PostUpdatePrompts.UpdateIntro {
            PostUpdatePrompts.nextIntro(
                outsideWorkouts: offer, homeDeficitSeen: defaults.bool(forKey: PostUpdatePrompts.homeDeficitSeenKey),
                workoutCaloriesSeen: false, shortcutIntroStep: 0, bluetoothScaleIntroSeen: false
            )
        }
        #expect(next(.show) == .outsideWorkouts)
        #expect(next() == .homeDeficit)
        PostUpdatePrompts.markAllSeenForFreshInstall(defaults)
        #expect(next() == .workoutCalories, "a new user chose in onboarding")
    }

    @Test func workoutCaloriesAreExplainedInEveryLanguage() throws {
        for language in LocalizationCatalogTests.appLanguages {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"), "\(language)")
            let bundle = try #require(Bundle(path: path))
            func text(_ key: String, _ table: String? = WorkoutCaloriesIntro.table) -> String {
                bundle.localizedString(forKey: key, value: "missing", table: table)
            }
            for key in [
                "How workout calories count", "Your goal already includes workouts",
                "They’re part of your Activity Level, so adding them again would count them twice.",
                "Just log food and weight",
                "After about 3 weeks, Fud AI can estimate your real burn from your own results, wherever you work out.",
                "Your watch may show a different number",
                "It can include calories you’d burn at rest, which Fud AI’s workout estimates leave out.",
                "Want your goal to follow your watch?",
            ] {
                #expect(text(key) != "missing", "\(language): \(key)")
            }
            // It names the setting as the switch in Settings does.
            #expect(text("Got it", nil) != "missing", "\(language)")
            #expect(text("Turn on Energy Burn to use Apple Health until your own logs take over.").contains(text("Energy Burn", nil)), "\(language)")
        }
    }

    @Test func aNewUserIsNeverOfferedOutsideWorkouts() throws {
        let suite = "PostUpdateExperienceTests.outside.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        #expect(outsideWorkoutsOffer(seen: defaults.bool(forKey: PostUpdatePrompts.outsideWorkoutsSeenKey)) == .show)
        PostUpdatePrompts.markAllSeenForFreshInstall(defaults)
        #expect(outsideWorkoutsOffer(seen: defaults.bool(forKey: PostUpdatePrompts.outsideWorkoutsSeenKey)) == .skip)
    }

    @Test func outsideWorkoutsOfferIsTranslatedInEveryLanguage() throws {
        for language in LocalizationCatalogTests.appLanguages {
            let path = try #require(Bundle.main.path(forResource: language, ofType: "lproj"), "\(language)")
            let bundle = try #require(Bundle(path: path))
            for key in ["Do you work out outside Fud AI?", "Turn On", "Not now"] {
                #expect(bundle.localizedString(forKey: key, value: "missing", table: nil) != "missing", "\(language): \(key)")
            }
        }
    }

    @Test func failedRefreshKeepsKnownUpdateButConfirmedUpToDateClearsIt() throws {
        let url = try #require(URL(string: "https://apps.apple.com/app/id6758935726"))
        let available = AppUpdateState.available(current: "9.0", latest: "9.1", url: url)
        let failed = AppUpdateState.failed(current: "9.0")
        let upToDate = AppUpdateState.upToDate(current: "9.0", latest: "9.0")

        #expect(AppUpdateState.idle.resolving(failed) == failed)
        #expect(available.resolving(failed) == available)
        #expect(!available.resolving(upToDate).isUpdateAvailable)
    }
}
