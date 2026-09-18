$ErrorActionPreference = "Stop"

$baseDir = "d:\Drkni8\ongoing\OnCabDriver\app\src\main"
$resDir = Join-Path $baseDir "res"
$layoutDir = Join-Path $resDir "layout"
$layoutsDir = Join-Path $resDir "layouts"
$buildGradle = "d:\Drkni8\ongoing\OnCabDriver\app\build.gradle"

$unusedDir = Join-Path $resDir "unused"
if (!(Test-Path $unusedDir)) { New-Item -ItemType Directory -Force -Path $unusedDir | Out-Null }

$unusedFiles = @("activity_custom_test.xml", "activity_kotlin_test.xml")
foreach ($f in $unusedFiles) {
    $src = Join-Path $layoutDir $f
    if (Test-Path $src) { Move-Item -Path $src -Destination $unusedDir -Force }
}

$categories = @{
    "registration" = @(
        "activity_aadhar_card.xml", "activity_vehicle_type.xml", "activity_authorized_letter.xml",
        "activity_blue_book.xml", "activity_car_color.xml", "activity_car_fitness.xml",
        "activity_car_picture.xml", "documents_details_activity.xml", "activity_driver_details.xml",
        "activity_driving_licence.xml", "activity_engine_chasis.xml", "activity_garage_address.xml",
        "activity_insurance_number_photo.xml", "activity_model_details.xml", "activity_number_plate_image.xml",
        "activity_owner_details.xml", "activity_pollution_photo.xml", "activity_purchase_expiry.xml",
        "activity_tax.xml", "activity_usage_details.xml", "activity_registration.xml", "activity_complete_registration.xml"
    )
    "main" = @(
        "activity_dashboard.xml", "activity_landing.xml", "activity_profile.xml", "activity_splash.xml", "activity_splash_screen.xml", "activity_updateprofile.xml"
    )
    "wallet" = @(
        "activity_bank_transfer.xml", "activity_earning_history.xml", "activity_earning_history2.xml", "earning_and_payment_view.xml",
        "activity_incentive.xml", "activity_offer.xml", "activity_recharge_details.xml",
        "activity_recharge_history.xml", "activity_recharge_plan.xml", "activity_recharge_for_friend.xml", "activity_wallet.xml", "activity_earning.xml"
    )
    "referral" = @(
        "activity_referral.xml", "activity_referral_history.xml"
    )
    "booking" = @(
        "activity_accept.xml", "activity_new_req_notification.xml", "activity_rider_selection.xml"
    )
    "misc" = @(
        "activity_help.xml", "privacy_policy_layout.xml", "term_and_condition_layout.xml", "activity_qrcode.xml", "activity_support.xml"
    )
}

foreach ($cat in $categories.Keys) {
    $catLayoutDir = Join-Path $layoutsDir "$cat\layout"
    if (!(Test-Path $catLayoutDir)) { New-Item -ItemType Directory -Force -Path $catLayoutDir | Out-Null }
    
    foreach ($file in $categories[$cat]) {
        $src = Join-Path $layoutDir $file
        if (Test-Path $src) {
            Move-Item -Path $src -Destination $catLayoutDir -Force
        }
    }
}

# Update build.gradle to support custom source sets
$gradleContent = Get-Content -Path $buildGradle -Raw
if ($gradleContent -notmatch "sourceSets \{") {
    $sourceSetsConfig = @"
    sourceSets {
        main {
            res.srcDirs = [
                'src/main/res/layouts/registration',
                'src/main/res/layouts/main',
                'src/main/res/layouts/wallet',
                'src/main/res/layouts/referral',
                'src/main/res/layouts/booking',
                'src/main/res/layouts/misc',
                'src/main/res'
            ]
        }
    }
"@
    # Insert before buildTypes
    $gradleContent = $gradleContent -replace "buildTypes \{", "$sourceSetsConfig`n`n    buildTypes {"
    Set-Content -Path $buildGradle -Value $gradleContent -Encoding UTF8
}

Write-Host "Driver layouts arranged."
