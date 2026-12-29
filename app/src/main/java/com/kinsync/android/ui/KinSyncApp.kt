package com.kinsync.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kinsync.android.AppContainer
import com.kinsync.android.alerts.PushTokenWorker
import com.kinsync.android.collector.MonitoringService
import com.kinsync.android.pairing.ProfileRole
import com.kinsync.android.pairing.WithdrawalWorker
import com.kinsync.android.ui.alerts.AlertsViewModel
import com.kinsync.android.ui.debug.DebugEventListScreen
import com.kinsync.android.ui.debug.DebugViewModel
import com.kinsync.android.ui.onboarding.ActivityRecognitionScreen
import com.kinsync.android.ui.onboarding.BatteryOptimizationScreen
import com.kinsync.android.ui.onboarding.ConsentScreen
import com.kinsync.android.ui.onboarding.RoleSelectionScreen
import com.kinsync.android.ui.onboarding.UsageAccessScreen
import com.kinsync.android.ui.pairing.CaregiverScreen
import com.kinsync.android.ui.pairing.CaregiverViewModel
import com.kinsync.android.ui.pairing.DisconnectingScreen
import com.kinsync.android.ui.pairing.FamilyScreen
import com.kinsync.android.ui.pairing.FamilyViewModel
import com.kinsync.android.ui.pairing.RegistrationScreen
import com.kinsync.android.ui.pairing.RegistrationViewModel
import com.kinsync.android.ui.summary.SummaryScreen
import com.kinsync.android.ui.summary.SummaryViewModel
import com.kinsync.android.ui.timeline.TimelineScreen
import com.kinsync.android.ui.timeline.TimelineViewModel
import com.kinsync.android.ui.vacation.VacationScreen
import com.kinsync.android.ui.vacation.VacationViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@Composable
fun KinSyncApp(container: AppContainer) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val coroutineScope = remember { CoroutineScope(SupervisorJob()) }

    // Read once, synchronously, so the first frame already opens the right screen.
    val startDestination = remember {
        KinSyncDestinations.startDestinationFor(
            state = container.consentManager.currentState(),
            registeredRole = container.pairingRepository.session.value?.role,
        )
    }

    // Installing an app update stops the monitoring service. Opening the app restarts it when
    // the elder has already consented and finished onboarding (starting it twice is harmless).
    LaunchedEffect(Unit) {
        if (startDestination == KinSyncDestinations.SUMMARY) {
            MonitoringService.start(context)
        }
        if (container.pairingRepository.isWithdrawing.value) {
            WithdrawalWorker.enqueue(context)
        }
    }

    // Collection stops at once; the backend is told as soon as there is a network (FR-7.3).
    val withdrawConsent = {
        MonitoringService.stop(context)
        coroutineScope.launch {
            container.consentManager.revokeConsentAndReset()
            if (container.pairingRepository.startWithdrawal()) {
                WithdrawalWorker.enqueue(context)
            }
        }
        Unit
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(KinSyncDestinations.ROLE) {
            RoleSelectionScreen(
                onRoleChosen = { role ->
                    navController.navigate(
                        when (role) {
                            ProfileRole.ELDER -> KinSyncDestinations.CONSENT
                            ProfileRole.CAREGIVER -> KinSyncDestinations.CAREGIVER_REGISTRATION
                        },
                    ) { launchSingleTop = true }
                },
            )
        }
        composable(KinSyncDestinations.CONSENT) {
            val consentState by container.consentManager.observeState()
                .collectAsState(initial = container.consentManager.currentState())
            val isWithdrawalPending by container.pairingRepository.isWithdrawing.collectAsState()
            ConsentScreen(
                isReconsent = consentState.needsReconsent,
                isWithdrawalPending = isWithdrawalPending,
                onAgree = {
                    val next = KinSyncDestinations.afterConsentFor(consentState)
                    coroutineScope.launch { container.consentManager.grantConsent() }
                    if (next == KinSyncDestinations.SUMMARY) {
                        // Re-consent: permissions are already granted, so resume collection.
                        MonitoringService.start(context)
                    }
                    navController.navigate(next) {
                        if (next == KinSyncDestinations.SUMMARY) {
                            popUpTo(KinSyncDestinations.CONSENT) { inclusive = true }
                        }
                    }
                },
                onDecline = withdrawConsent,
            )
        }
        composable(KinSyncDestinations.USAGE_ACCESS) {
            UsageAccessScreen(
                onContinue = { navController.navigate(KinSyncDestinations.ACTIVITY_RECOGNITION) },
            )
        }
        composable(KinSyncDestinations.ACTIVITY_RECOGNITION) {
            ActivityRecognitionScreen(
                onContinue = {
                    val next = KinSyncDestinations.afterActivityRecognitionFor(
                        container.consentManager.currentState(),
                    )
                    if (next == KinSyncDestinations.SUMMARY) {
                        // Opened from the summary or debug screen: register for activity
                        // transitions now that the permission may be on (starting the service
                        // twice is harmless).
                        MonitoringService.start(context)
                        navController.popBackStack()
                    } else {
                        navController.navigate(next)
                    }
                },
            )
        }
        composable(KinSyncDestinations.BATTERY_OPTIMIZATION) {
            BatteryOptimizationScreen(
                onContinue = {
                    coroutineScope.launch { container.consentManager.completeOnboarding() }
                    MonitoringService.start(context)
                    navController.navigate(KinSyncDestinations.SUMMARY) {
                        // Onboarding is over: "back" must not return to it or to the role choice.
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
        composable(KinSyncDestinations.SUMMARY) {
            val summaryViewModel: SummaryViewModel = viewModel(
                factory = SummaryViewModel.Factory(container, context.applicationContext),
            )
            val nudgePhase by container.nudge.phase.collectAsState()
            SummaryScreen(
                viewModel = summaryViewModel,
                nudgePhase = nudgePhase,
                onConfirmOk = {
                    val answeredAt = System.currentTimeMillis()
                    coroutineScope.launch { container.activityReporter.report(answeredAt) }
                },
                onAllowActivityRecognition = {
                    navController.navigate(KinSyncDestinations.ACTIVITY_RECOGNITION)
                },
                onOpenTimeline = { navController.navigate(KinSyncDestinations.TIMELINE) },
                onOpenFamily = { navController.navigate(KinSyncDestinations.FAMILY) },
                onOpenVacation = { navController.navigate(KinSyncDestinations.VACATION) },
                onOpenDetails = { navController.navigate(KinSyncDestinations.DEBUG) },
            )
        }
        composable(KinSyncDestinations.TIMELINE) {
            val timelineViewModel: TimelineViewModel = viewModel(
                factory = TimelineViewModel.Factory(container, context.applicationContext),
            )
            TimelineScreen(viewModel = timelineViewModel)
        }
        composable(KinSyncDestinations.FAMILY) {
            val session by container.pairingRepository.session.collectAsState()
            val isWithdrawing by container.pairingRepository.isWithdrawing.collectAsState()
            if (isWithdrawing) {
                DisconnectingScreen(onRetry = { WithdrawalWorker.enqueue(context) })
            } else if (session?.role != ProfileRole.ELDER) {
                RegistrationScreen(
                    role = ProfileRole.ELDER,
                    viewModel = viewModel(
                        factory = RegistrationViewModel.Factory(ProfileRole.ELDER, container.pairingRepository),
                    ),
                )
            } else {
                FamilyScreen(
                    viewModel = viewModel(factory = FamilyViewModel.Factory(container)),
                    isTestTiming = container.checkInRules.isTestTiming,
                )
            }
        }
        composable(KinSyncDestinations.VACATION) {
            VacationScreen(
                viewModel = viewModel(factory = VacationViewModel.Factory(container)),
                isTestTiming = container.checkInRules.isTestTiming,
            )
        }
        composable(KinSyncDestinations.CAREGIVER_REGISTRATION) {
            val session by container.pairingRepository.session.collectAsState()
            LaunchedEffect(session) {
                if (session != null) {
                    navController.navigate(KinSyncDestinations.CAREGIVER) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            }
            RegistrationScreen(
                role = ProfileRole.CAREGIVER,
                viewModel = viewModel(
                    factory = RegistrationViewModel.Factory(ProfileRole.CAREGIVER, container.pairingRepository),
                ),
            )
        }
        composable(KinSyncDestinations.CAREGIVER) {
            val session by container.pairingRepository.session.collectAsState()
            LaunchedEffect(session) {
                // The backend no longer knows this phone, so it has to be registered again.
                if (session == null) {
                    navController.navigate(KinSyncDestinations.CAREGIVER_REGISTRATION) {
                        popUpTo(0) { inclusive = true }
                    }
                }
            }
            LaunchedEffect(Unit) {
                container.alertNotifier.createChannel()
                PushTokenWorker.enqueue(context)
            }
            CaregiverScreen(
                viewModel = viewModel(factory = CaregiverViewModel.Factory(container.pairingRepository)),
                alertsViewModel = viewModel(factory = AlertsViewModel.Factory(container)),
                canNotify = container.alertNotifier::canNotify,
            )
        }
        composable(KinSyncDestinations.DEBUG) {
            val debugViewModel: DebugViewModel = viewModel(
                factory = DebugViewModel.Factory(container, context.applicationContext),
            )
            DebugEventListScreen(
                viewModel = debugViewModel,
                onAllowActivityRecognition = {
                    navController.navigate(KinSyncDestinations.ACTIVITY_RECOGNITION)
                },
                onRevokeConsent = {
                    withdrawConsent()
                    navController.navigate(KinSyncDestinations.CONSENT) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }
    }
}
