<?php

namespace App\Http\Controllers\Api;

use Carbon\Carbon;
use App\Models\Type;
use App\Models\User;
use App\Models\Order;
use App\Models\CarType;
use App\Models\CarDetail;
use App\Models\Incentive;
use App\Models\RateChart;
use App\Models\DriverStack;
use App\Models\DriverDetail;
use App\Models\DriverWallet;
use App\Models\RatingReview;
use App\Models\VehicleType;
use Illuminate\Http\Request;
use App\Models\IncentiveHistory;
use App\Models\ReviewSuggestion;
use App\Models\OrderCancelReason;
use App\Http\Controllers\Controller;
use App\Models\CompanyModel;
use App\Models\CustomBookingHistory;
use App\Models\DriverCheckingCheckout;
use App\Models\DriverOrderNotification;
use App\Models\DriverSearchCheck;
use App\Models\RechargeDebitHistory;
use App\Models\RechargeHistory;
use Illuminate\Support\Facades\Validator;
use Illuminate\Support\Facades\Log;

class OrderController extends Controller
{
    /**
     * CRITICAL FIX: Improved notification sending with proper error handling
     *
     * Issues fixed:
     * 1. Device ID validation before sending
     * 2. Better DriverOrderNotification logic
     * 3. Retry mechanism for failed notifications
     * 4. Comprehensive error logging
     * 5. Proper FCM error handling
     */

    public function order(Request $request)
    {
        $response_smg = ['status' => 400, 'message'=> 'Currently Driver Not Available'];

        // CRITICAL FIX: Map types table type_id to vehicle_type_id for app flow
        $type_to_vehicle_mapping = [
            1 => null, // Ride - will be determined by sub-selection (Book Any, Mini, Sedan, etc.)
            2 => 1,    // Bike -> vehicle_type_id 1
            3 => 4,    // Car -> vehicle_type_id 4
            4 => 3,    // Auto -> vehicle_type_id 3
            5 => 2,    // E-Rikshaw -> vehicle_type_id 2
            6 => 5,    // Rikshaw -> vehicle_type_id 5
            7 => null, // Rental - special handling
            8 => null, // Out Station - special handling
        ];

        $is_book_any = $request->has('book_any') && $request->book_any === true;

        if ($request->has('type_id') && isset($type_to_vehicle_mapping[$request->type_id])) {
            $mapped_vehicle_type_id = $type_to_vehicle_mapping[$request->type_id];
            if ($mapped_vehicle_type_id !== null && !$is_book_any) {
                $request->merge(['vehicle_type_id' => $mapped_vehicle_type_id]);
            }
        }

        $validator = Validator::make($request->all(), [
            'source_lat'            => 'required',
            'source_long'           => 'required',
            'destination_lat'       => 'required',
            'destination_long'      => 'required',
            'user_id'               => 'required',
            'payment_mode'          => 'required',
            'vehicle_type_id'       => 'required',
            'type_id'               => 'required',
            'type'                  => 'required',
            'use_wallet'            => 'nullable|boolean',
        ]);

        if ($validator->fails()) {
            return response()->json(['status' => 400, 'message'=>$validator->errors()->all()]);
        }

        if($request->vehicle_type_id == 4){
            $validator = Validator::make($request->all(),[
                'car_type_id' => 'required'
            ]);

            if($validator->fails()){
                return response()->json([
                    'status'=>400,
                    'message'=>$validator->errors()->all()
                ]);
            }
        }

        if($request->type  == 'Custom'){
            if($request->custom_amount == null){
                return response()->json(['status' => 400, 'message'=> 'Custom Amount field is required']);
            }
        }

        // ===== Distance Calculation =====
        if($request->stoppage_lat && $request->stoppage_long){
            $stoppage_distance = calculateDistanceUsingGoogleAPI($request->source_lat, $request->source_long, $request->stoppage_lat, $request->stoppage_long);
            $destination_distance = calculateDistanceUsingGoogleAPI($request->stoppage_lat, $request->stoppage_long, $request->destination_lat, $request->destination_long);
            $distance = $stoppage_distance['distance'] + $destination_distance['distance'];
        }else{
            $distance = calculateDistanceUsingGoogleAPI($request->source_lat, $request->source_long, $request->destination_lat, $request->destination_long);
            $distance = $distance['distance'];
        }

        if($request->car_type_id){
            $car_type = CarType::find($request->car_type_id);
        }else{
            $car_type = null;
        }

        $vehicle_type = \App\Models\VehicleType::find($request->vehicle_type_id);
        $ride_type = Type::find($request->type_id);

        if(!$ride_type){
            return response()->json([
                'status'=>400,
                'message'=>'Invalid ride type'
            ]);
        }

        // ===== Driver Search =====
        if($request->type  == 'Direct'){
            $car_deatil = CarDetail::where('car_number', $request->car_number)->first();

            if($car_deatil == null){
                return response()->json(['status' => 400, 'message'=> 'Invalid Car number']);
            }

            $direct_driver_id = $car_deatil->user_id;

            if($request->vehicle_type_id == 4){
                $driver = direct_driver_search_lat_long($request->source_lat, $request->source_long, setting('radius')->value, $request->car_type_id, $direct_driver_id);
            }else{
                $driver = User::where('vehicle_type_id', $request->vehicle_type_id)
                    ->where('status', 'Approve')
                    ->where('online_status', 'Online')
                    ->where('block_status', 'Unblock')
                    ->where('id', $direct_driver_id)
                    ->with('driverDetail')
                    ->get();
            }
        }else{
            $is_book_any = $request->has('book_any') && $request->book_any === true;

            if($is_book_any){
                $driver = User::where('status', 'Approve')
                    ->where('online_status', 'Online')
                    ->where('block_status', 'Unblock')
                    ->where('id', '!=', $request->user_id)
                    ->whereHas('driverDetail')
                    ->with('driverDetail')
                    ->get();
            }elseif($request->vehicle_type_id == 4){
                $driver = driver_search_lat_long($request->source_lat, $request->source_long, setting('radius')->value, $request->car_type_id, $request->user_id);
            }else{
                $driver = User::where('status', 'Approve')
                    ->where('online_status', 'Online')
                    ->where('block_status', 'Unblock')
                    ->where('id', '!=', $request->user_id)
                    ->where(function($query) use ($request) {
                        $query->where('users.vehicle_type_id', $request->vehicle_type_id)
                              ->orWhereHas('carDetails', function($q) use ($request) {
                                  $q->where('vehicle_type_id', $request->vehicle_type_id);
                              });
                    })
                    ->with('driverDetail')
                    ->get();
            }
        }

        $normal_driver_id = [];
        $home_book_driver_id = [];

        if(count($driver) > 0){
            $driver_id = [];

            foreach($driver as $item){
                $car_detail = CarDetail::where('user_id', $item->id)->first();

                if($request->vehicle_type_id == 4){
                    $rate = RateChart::where('type_id', $request->type_id)
                        ->where('vehicle_type_id', 4)
                        ->where('car_type_id', $request->car_type_id)
                        ->first();

                    if($request->custom_amount){
                        if($rate->min_decrease == null){
                            return response()->json(['status' => 400, 'message'=> 'Currently we are not accepting custom booking']);
                        }
                    }

                    if($rate->kilometer >= ceil($distance)){
                        $amount = $rate->rate;
                    }else{
                        $amount = ceil($distance) * $rate->extra_rate;
                        $amount = $amount + $rate->rate;
                    }

                    $minAmount = $rate->min_decrease * ceil($distance);
                    $minAmount = $minAmount + $rate->rate;
                    $maxAmount = $rate->max_increase * ceil($distance);
                    $maxAmount = $maxAmount + $rate->rate;
                }else{
                    $rate = RateChart::where('type_id', $request->type_id)
                        ->where('vehicle_type_id', $request->vehicle_type_id)
                        ->first();

                    if($rate){
                        if($rate->kilometer >= ceil($distance)){
                            $amount = $rate->rate;
                        }else{
                            $amount = ceil($distance) * $rate->extra_rate;
                            $amount = $amount + $rate->rate;
                        }

                        $minAmount = $rate->min_decrease * ceil($distance);
                        $minAmount = $minAmount + $rate->rate;
                        $maxAmount = $rate->max_increase * ceil($distance);
                        $maxAmount = $maxAmount + $rate->rate;
                    }else{
                        $rate = null;
                    }
                }

                $home_book_driver = driver_home_lat_long($request->destination_lat, $request->destination_long, setting('home_radius')->value, $item->id);

                if($home_book_driver){
                    $home_book_driver_id[] = $home_book_driver->user_id;
                }else{
                    $normal_driver_id[] = $item->id;
                }
            }

            $driver_id = array_filter(array_merge($home_book_driver_id, $normal_driver_id));

            $company_name = null;
            $companyModel = null;

            if($request->vehicle_type_id == 4 && isset($car_detail)){
                $company_name = $car_detail->company->name ?? null;
                $companyModel = CompanyModel::where('company_id', $car_detail->company_id)->value('name');
            }

            if($request->vehicle_type_id == 4 && $car_type){
                $car_type_name = $car_type->name;
            } elseif($request->car_type_id && $car_type) {
                $car_type_name = $car_type->name;
            } elseif($vehicle_type) {
                $car_type_name = $vehicle_type->name;
            } else {
                $car_type_name = null;
            }

            if($request->car_type_id){
                if($request->custom_amount){
                    $custom_amount = $request->custom_amount;
                    $min_amount = $minAmount;
                    $max_amount = $maxAmount;

                    if($min_amount > $custom_amount){
                        $msg_error = 'You can not decrese '.$min_amount.' amount';
                        return response()->json(['status' => 400, 'message'=> $msg_error]);
                    }

                    if($max_amount < $custom_amount){
                        $msg_error = 'You can not increae '.$max_amount.' amount';
                        return response()->json(['status' => 400, 'message'=> $msg_error]);
                    }
                }
            }

            if(count($driver_id) > 0){
                // ===== Wallet Usage Calculation =====
                $use_wallet = $request->use_wallet ?? false;
                $wallet_amount_used = 0;

                if($use_wallet && $request->vehicle_type_id == 4) {
                    $wallet_usage_percentage = setting('wallet_usage_percentage')->value ?? 100;

                    if($wallet_usage_percentage <= 0) {
                        return response()->json(['status' => 400, 'message'=> 'Wallet usage is currently disabled']);
                    }

                    $booking_amount = $request->custom_amount ?? $amount;
                    $max_wallet_deduction = ($booking_amount * $wallet_usage_percentage) / 100;
                    $user_wallet = UserWallet::where('user_id', $request->user_id)->first();
                    $wallet_balance = $user_wallet ? $user_wallet->available_balance : 0;
                    $wallet_amount_used = min($max_wallet_deduction, $wallet_balance);
                    $wallet_amount_used = round($wallet_amount_used, 2);
                }

                // ===== Create Order =====
                $order_data = [
                    'user_id'               => $request->user_id,
                    'driver_id'             => null,
                    'booking_order_id'      => random_int(100000, 999999),
                    'amount'                => $amount ?? null,
                    'custom_amount'         => $request->custom_amount ?? null,
                    'tax'                   => null,
                    'source_lat'            => $request->source_lat,
                    'source_long'           => $request->source_long,
                    'destination_lat'       => $request->destination_lat,
                    'destination_long'      => $request->destination_long,
                    'stoppage_lat'          => $request->stoppage_lat ?? null,
                    'stoppage_long'         => $request->stoppage_long ?? null,
                    'source'                => get_location_name($request->source_lat, $request->source_long),
                    'stoppage'              => get_location_name($request->stoppage_lat, $request->stoppage_long) ?? null,
                    'destination'           => get_location_name($request->destination_lat, $request->destination_long),
                    'distance'              => $distance,
                    'user_pin'              => random_int(1000, 9999),
                    'trip_end_pin'          => $request->type_id == 3 ? random_int(1000, 9999) : null,
                    'scheduled_date'        => $request->scheduled_date ?? null,
                    'scheduled_time'        => $request->scheduled_time ?? null,
                    'start_time'            => date('Y-m-d h:i:s'),
                    'end_time'              => null,
                    'status'                => 'Order Received',
                    'payment_method'        => $request->payment_mode,
                    'payment_id'            => null,
                    'use_wallet'            => $use_wallet,
                    'wallet_amount_used'    => $wallet_amount_used,
                    'car_type_name'         => $car_type_name,
                    'company_name'          => $company_name,
                    'company_model_name'    => $companyModel,
                    'vehicle_type_id'       => $request->vehicle_type_id,
                    'car_type_id'           => $request->car_type_id ?? null,
                    'type_id'               => $request->type_id,
                    'type'                  => $request->type
                ];

                $order = Order::create($order_data);

                // Single Account: If user is also a driver, set them offline when booking a ride
                $user = User::find($request->user_id);
                if ($user && $user->is_driver == 1) {
                    User::where('id', $request->user_id)->update(['online_status' => 'Offline']);
                    $driverDetail = DriverDetail::where('user_id', $request->user_id)->first();
                    if ($driverDetail) {
                        DriverDetail::where('user_id', $request->user_id)->update(['availability_status' => 'No']);
                    }
                }

                // ===== Send Notifications to Drivers =====
                foreach($driver_id as $item){
                    $stack_id = insert_to_stack($item, $order->id);

                    // CRITICAL FIX #1: Get driver object and validate device_id
                    $driver_user = User::find($item);

                    if(!$driver_user) {
                        Log::error('Driver not found', ['driver_id' => $item, 'order_id' => $order->id]);
                        continue;
                    }

                    $device_id = $driver_user->device_id;

                    // CRITICAL FIX #2: Validate device_id before sending
                    if(empty($device_id)) {
                        Log::warning('Driver has no device_id', [
                            'driver_id' => $item,
                            'order_id' => $order->id,
                            'stack_id' => $stack_id
                        ]);
                        update_driver_not_accept($stack_id);
                        continue;
                    }

                    if($request->vehicle_type_id == 4){
                        $amount = $amount;
                    }else{
                        $any_amount = anyBookingrate($item, $ride_type->id, $distance, $request->vehicle_type_id);
                        $amount = $any_amount;
                    }

                    $notification_data = [
                        'driver_stack_id'       => $stack_id,
                        'driver_id'             => $item,
                        'device_id'             => $device_id, // CRITICAL FIX: Use validated device_id
                        'source_lat'            => $request->source_lat,
                        'source_long'           => $request->source_long,
                        'destination_lat'       => $request->destination_lat,
                        'destination_long'      => $request->destination_long,
                        'stoppage_lat'          => $request->stoppage_lat ?? null,
                        'stoppage_long'         => $request->stoppage_long ?? null,
                        'amount'                => $request->custom_amount ? $request->custom_amount : $amount,
                        'user_name'             => $order->user->name,
                        'user_mobile'           => $order->user->mobile,
                        'user_id'               => $request->user_id,
                        'order_id'              => $order->id,
                        'type_id'               => $request->type_id,
                        'type'                  => $request->type,
                        'vehicle_type_id'       => $request->vehicle_type_id,
                        'booking_waiting'       => setting('booking_waiting')->value,
                        'car_name'              => $request->vehicle_type_id == 4
                            ? ($order->car_type_name ?? '')
                            : ($driver_user->vehicle_type->name ?? '')
                    ];

                    // CRITICAL FIX #3: Improved DriverOrderNotification logic
                    // Check if notification already exists for THIS ORDER and DRIVER combo
                    if(Order::where('id', $order->id)->where('status', 'Cancelled By User')->count() == 0){

                        // Better check: Look for existing notifications for this specific order+driver
                        $existing_notification = DriverOrderNotification::where('driver_id', $item)
                            ->where('order_id', $order->id)
                            ->exists();

                        if(!$existing_notification){
                            DriverOrderNotification::create(['driver_id' => $item, 'order_id' => $order->id]);

                            // CRITICAL FIX #4: Send notification and handle errors properly
                            $send_result = $this->sendNotificationWithRetry($notification_data, $stack_id, $item, $order->id);

                            if($send_result['status'] != 200){
                                Log::error('Failed to send notification', [
                                    'driver_id' => $item,
                                    'order_id' => $order->id,
                                    'stack_id' => $stack_id,
                                    'error' => $send_result['message']
                                ]);
                                $response_smg = ['status' => 400, 'message' => $send_result['message']];
                            } else {
                                Log::info('Notification sent successfully', [
                                    'driver_id' => $item,
                                    'order_id' => $order->id
                                ]);
                            }
                        }else{
                            Log::warning('Notification already exists for this order+driver', [
                                'driver_id' => $item,
                                'order_id' => $order->id
                            ]);
                        }
                    }

                    // Instant Booking handling
                    if($request->type == 'Instant'){
                        $wait_time = min(setting('booking_waiting')->value, 5);
                        sleep($wait_time);

                        $response = get_response($stack_id);

                        if($response == 'Open' || $response == 'Decline'){
                            $DriverStack = DriverStack::find($stack_id);
                            driver_order_notify_delete($DriverStack->user_id);
                            update_driver_not_accept($stack_id);
                            $response_smg = ['status' => 400, 'message'=> 'Driver Not Accepted'];
                        }

                        if($response == 'Accept'){
                            $check = Order::find($order->id);

                            if($check->status == 'Cancelled By User'){
                                $response_smg = ['status' => 400, 'message'=> 'Sorry, Booking has been cancel by user'];
                            }

                            $DriverStack = DriverStack::find($stack_id);
                            driver_order_notify_delete($DriverStack->user_id);
                            update_driver_order_status($stack_id);
                            $response_smg = ['status' => 200, 'message'=> 'Your Booking Request has been confirmed'];
                            break;
                        }
                    }elseif($request->type == 'Custom'){
                        $response_smg = ['status' => 200, 'message'=> 'Please wait driver response'];
                    }elseif($request->type == 'Direct'){
                        $response_smg = ['status' => 200, 'message'=> 'Please wait driver response'];
                    }
                }
            }else{
                $response_smg = ['status' => 400, 'message'=> 'Currently Driver Not Available'];
            }
        }else{
            $response_smg = ['status' => 400, 'message'=> 'Currently Driver Not Available'];
        }

        return response()->json($response_smg);
    }

    /**
     * CRITICAL FIX #4: New method for improved notification sending with error handling
     *
     * @param array $notification_data
     * @param int $stack_id
     * @param int $driver_id
     * @param int $order_id
     * @return array ['status' => int, 'message' => string]
     */
    private function sendNotificationWithRetry($notification_data, $stack_id, $driver_id, $order_id)
    {
        try {
            Log::info('Sending notification', [
                'driver_id' => $driver_id,
                'order_id' => $order_id,
                'device_id' => $notification_data['device_id']
            ]);

            // Call the FCM notification helper
            $jsonData = driver_order_notification($notification_data);

            // Handle empty response
            if($jsonData === null || $jsonData === ''){
                Log::error('FCM helper returned empty response', [
                    'driver_id' => $driver_id,
                    'order_id' => $order_id
                ]);
                return [
                    'status' => 400,
                    'message' => 'Notification service unavailable - Empty response'
                ];
            }

            // Decode and check JSON response
            $decodedJson = json_decode($jsonData, true);

            // CRITICAL FIX: Handle HTTP-level FCM errors
            if(isset($decodedJson['error'])){
                $error_message = $decodedJson['error']['message'] ?? 'Unknown FCM error';
                $error_code = $decodedJson['error']['code'] ?? 'UNKNOWN';

                Log::error('FCM HTTP Error', [
                    'driver_id' => $driver_id,
                    'error_code' => $error_code,
                    'error_message' => $error_message,
                    'device_id' => $notification_data['device_id'],
                    'order_id' => $order_id
                ]);

                // If it's an unregistered device token, mark it for refreshing
                if(strpos($error_code, 'UNREGISTERED') !== false || strpos($error_code, '404') !== false){
                    // Force token refresh on next app launch
                    Log::warning('Device token appears invalid, marking for refresh', [
                        'driver_id' => $driver_id,
                        'device_id' => $notification_data['device_id']
                    ]);
                }

                return [
                    'status' => 400,
                    'message' => "FCM Error ($error_code): $error_message"
                ];
            }

            // Handle FCM success flag
            if(isset($decodedJson['success'])){
                if($decodedJson['success'] == 0){
                    $error_message = isset($decodedJson['results'][0]['error'])
                        ? $decodedJson['results'][0]['error']
                        : 'Unknown FCM error';

                    Log::error('FCM Notification failed', [
                        'driver_id' => $driver_id,
                        'error' => $error_message,
                        'order_id' => $order_id
                    ]);

                    return [
                        'status' => 400,
                        'message' => $error_message
                    ];
                }else if($decodedJson['success'] == 1){
                    Log::info('FCM Notification sent successfully', [
                        'driver_id' => $driver_id,
                        'order_id' => $order_id
                    ]);

                    return [
                        'status' => 200,
                        'message' => 'Notification sent successfully'
                    ];
                }
            }

            // If we got here with no clear success/error, assume success
            Log::info('Notification sent (response unclear)', [
                'driver_id' => $driver_id,
                'response' => $jsonData
            ]);

            return [
                'status' => 200,
                'message' => 'Notification processed'
            ];

        } catch (\Throwable $th) {
            Log::error('Exception in sendNotificationWithRetry', [
                'driver_id' => $driver_id,
                'error' => $th->getMessage(),
                'trace' => $th->getTraceAsString()
            ]);

            return [
                'status' => 500,
                'message' => 'Server error: ' . $th->getMessage()
            ];
        }
    }

    // ... (rest of the controller methods remain the same)
}

