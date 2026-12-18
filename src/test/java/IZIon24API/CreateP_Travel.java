package IZIon24API;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import org.testng.Assert;
import org.testng.annotations.Test;

import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import testApi.ApiHelper;
import testApi.baseTest;

public class CreateP_Travel extends baseTest {
	ApiHelper apiHelper = new ApiHelper();
	PaymentPolicy paymentPolicy = new PaymentPolicy();
	
	// ======================= BIẾN DÙNG CHUNG GIỮA CÁC STEP =======================
		private static String EBTaccessToken; // set ở login_shouldReturnAccessToken
		private String journeyId;             // set ở journeyStart
		private String processId;             // set ở journeyStart (= proposalNo, dạng IZIPL...)
		private String billId;                // MỤC TIÊU: set ở billGeneration
		private String paymentAmount;         // set ở billGeneration	
		// ======================= TEST FLOW =======================

		@Test
		public void login_shouldReturnAccessToken() {
			Map<String, String> body = new HashMap<>();
			body.put("username", ebaoUser);
			body.put("password", ebaoPass);

			Response response =
				given()
					.contentType(ContentType.JSON)
					.accept("*/*")
					.header("Cache-Control", "no-cache")
					.body(body)
					.log().all()
				.when()
					.post("/cas/ebao/v2/json/tickets")
				.then()
					.log().all()
					.statusCode(200)
					.time(lessThan(3000L))
					.body("access_token", notNullValue())
					.body("access_token", not(emptyString()))
					.body("expire_in", greaterThan(0))
					.body("authResult", equalTo(true))
					.body("auth_result", equalTo(true))
					.body("err_code", equalTo(""))
					.body("retry_times", equalTo(0))
					.body("trace_id", notNullValue())
					.extract().response();

			// Lưu token để dùng cho các API sau (tương đương pm.environment.set)
			EBTaccessToken = response.jsonPath().getString("access_token");
			System.out.println("Access token: " + EBTaccessToken);
		}

		public static String getAccessToken() {
			return EBTaccessToken;
		}

		@Test(enabled = false)
		public void authGenerateOTP() {
			Map<String, Object> body = new HashMap<>();
			body.put("mobileNumber", phone);
			body.put("voiceProvider", "sms");
			body.put("isOtpResend", false);
			body.put("language", "vi");
			body.put("deviceId", deviceId);
			body.put("isConsentChecked", true);

			apiHelper.spec("LogIn")
				.header("X-Firebase-AppCheck", appCheckToken)
				.body(body)
			.when()
				.post(baseUrl + "/auth/generate-otp")
			.then()
				.statusCode(200);
		}

		@Test
		public void loginUser() {
			Map<String, Object> body = new HashMap<>();
			body.put("mpin", mpin);
			body.put("mobileNumber", phone);
			body.put("deviceType", deviceType);
			body.put("deviceName", "iPhone14,2");
			body.put("deviceId", deviceId);
			body.put("appVersion", "0.0.784");
			body.put("appsflyerData", "{}");
			body.put("appsflyerId", deviceId);
			body.put("deviceToken", deviceToken);
			body.put("withEBTToken", false);

			Response res = given()
					.contentType(ContentType.JSON)
					.body(body)
				.when()
					.post(baseUrl + "/auth/validate-mpin-phone")
				.then()
					.statusCode(200)
					.extract().response();

			System.out.println(res);
			ApiHelper.accessToken = res.jsonPath().getString("data.accessToken");
			
			
			Assert.assertNotNull(ApiHelper.accessToken, "Không lấy được token, response: " + res.asString());
		}
		

		// phụ thuộc cả login eBao (cần EBTaccessToken) để đảm bảo thứ tự chạy
		@Test(dependsOnMethods = { "loginUser", "login_shouldReturnAccessToken" })
		public void loadProductByRule() {
			Map<String, Object> body = new HashMap<>();
			body.put("ProductSubCategory", "20");
			body.put("ProductCategory", "5");
			body.put("TravelType", req("TravelType"));
			body.put("ReturnType", req("ReturnType"));
			body.put("NumberOfTravellers", req("NumberOfTravellers"));
			body.put("NumberOfAdults", req("NumberOfAdults"));
			body.put("NumberOfChildren", req("NumberOfChildren"));
			body.put("Destination", req("Destination"));
			body.put("StartDate", req("StartDate"));
			body.put("EndDate", req("EndDate"));

			Response res = given()
					.contentType(ContentType.JSON)
					.accept(ACCEPT)
					.header("Authorization", "Bearer " + EBTaccessToken) // token ngắn của eBao, khác JWT Cognito
					.header("User-Agent", uaPrefix + "SearchExtendedScreen")
					.body(body)
					.log().ifValidationFails()
				.when()
					.post("https://sandbox-sg-gw.insuremo.com/fecredit/1.0/v1/loadTravelProductsList")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();

			Assert.assertFalse(res.asString().isBlank(), "Response rỗng");
			System.out.println(res);
		}

		@Test(dependsOnMethods = "loadProductByRule")
		public void getPlanDetail() {
			Map<String, Object> body = new LinkedHashMap<>();
		    body.put("CarrierProductId", req("productid"));
		    body.put("CarrierPlanId", req("planID"));
		    body.put("CarrierId", req("carrierId"));
		    body.put("ProductCategory", "5");
		    body.put("ProductSubCategory", "20");
		    body.put("IsDiscount", "N");
		    body.put("Gender", "NA");
		    body.put("TravelType", req("TravelType"));
		    body.put("ReturnType", req("ReturnType"));
		    body.put("NumberOfTravellers", req("NumberOfTravellers"));
		    body.put("NoOfAdults", req("NumberOfAdults"));     // để rỗng đúng như JSON mẫu
		    body.put("NoOfChildren", req("NumberOfChildren"));
		    body.put("Destination", req("Destination"));
		    body.put("StartDate", req("StartDate"));
		    body.put("EndDate", req("EndDate"));
		    body.put("LangId", "vi_VN"); 


		    Response res = given()
		            .contentType(ContentType.JSON)
		            .accept(ACCEPT)
		            .header("Authorization", "Bearer " + EBTaccessToken)
		            .header("User-Agent", uaPrefix + "SearchExtendedScreen")
		            .body(body)
		            .log().ifValidationFails()
		        .when()
		            .post("https://sandbox-sg-gw.insuremo.com/fecredit/1.0/v1/loadTravelProductPlanDocument")
		        .then()
		            .log().ifValidationFails()
		            .statusCode(200)
		            .extract().response();

		    Assert.assertFalse(res.asString().isBlank(), "Response rỗng");
		    System.out.println(res.asString());
		}

		@Test(dependsOnMethods = {"loginUser","getPlanDetail"})
		public void journeyStart() {
			Map<String, Object> body = new LinkedHashMap<>();
		    body.put("productId", req("productid"));
		    body.put("planId", req("planID"));
		    body.put("carrierId", req("carrierId"));
		    body.put("carrierProductCategory", "5");
		    body.put("carrierProductSubCategory", "20");
		    body.put("travelType", req("TravelType"));
		    body.put("tripType", req("ReturnType"));
		    body.put("numberOfPeople", req("NumberOfTravellers"));
		    body.put("numberOfAdults", req("NumberOfAdults"));     // để rỗng đúng như JSON mẫu
		    body.put("numberOfChildren", req("NumberOfChildren"));
		    body.put("destinationCountries", req("Destination"));
		    body.put("departureDate", req("StartDate"));
		    body.put("arrivalDate", req("EndDate"));
		    body.put("returnOrOneWay", req("ReturnType"));

			
			Response res = apiHelper.authSpec("SearchExtendedScreen")
					.body(body)
				.when()
					.post(baseUrl + "/journey/start")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.extract().response();

			JsonPath json = res.jsonPath();
			journeyId = json.getString("id");
			processId = json.getString("data.processId");
			ApiHelper.reviewFields = json.getList("data.fields");

			System.out.println("done journeyStart");
			Assert.assertNotNull(processId, "Không lấy được processId, response: " + res.asString());
			System.out.println("processID: " + processId);
		}

		@Test(dependsOnMethods = "journeyStart")
		public void submitIdentity() {
		    // ===== Chủ hợp đồng =====
			for (String id : new String[] {"policyHolderPassportNumber", "policyHolderEmail"}) {
		        apiHelper.fillFromExcel(id);
		    }
			
		    // ===== Thành viên 0 (ẩn): lấy từ chủ hợp đồng =====
		    copyPolicyHolderToMember0();
		    
		    // ===== Thành viên 1..n-1 (hiển thị): lấy từ Excel =====
		    int numberOfInsured = Integer.parseInt(req("NumberOfTravellers"));
		    String[] memberFields = {
		        "insuredFullName_", "insuredMemberDob_", "insuredGender_",
		        "insuredPassportNumber_", "insuredNationality_"
		    };
		    for (int i = 1; i < numberOfInsured; i++) {
		        for (String prefix : memberFields) {
		            apiHelper.fillFromExcel(prefix + i);
		        }
		    }

		    Response res = apiHelper.authSpec("IdentityVerification")
		            .contentType("application/json; charset=UTF-8")
		            .body(Map.of("processId", processId, "fields", ApiHelper.reviewFields))
		        .when()
		            .post(baseUrl + "/journey/submit-field")
		        .then()
		            .log().ifValidationFails()
		            .statusCode(200)
		            .body("data.fields", notNullValue())
		            .extract().response();

		    ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
		}
		
		/** Copy thông tin chủ hợp đồng sang thành viên 0 (field ẩn nhưng required). */
		private void copyPolicyHolderToMember0() {
		    Map<String, String> mapping = new LinkedHashMap<>();
		    mapping.put("policyHolderFullName",       "policyHolderFullName");
		    mapping.put("policyHolderDateOfBirth",      "policyHolderDateOfBirth");
		    mapping.put("policyHolderGender",         "policyHolderGender");
		    mapping.put("policyHolderPassportNumber", "policyHolderPassportNumber");
		    mapping.put("policyHolderNationality",    "policyHolderNationality");

		    for (Map.Entry<String, String> e : mapping.entrySet()) {
		        Object value = findField(e.getValue()).get("value");
		        findField(e.getKey()).put("value", value);
		    }
		}

		@SuppressWarnings("unchecked")
		private Map<String, Object> findField(String id) {
		    for (Object f : ApiHelper.reviewFields) {
		        Map<String, Object> field = (Map<String, Object>) f;
		        if (id.equals(field.get("id"))) return field;
		    }
		    throw new AssertionError("Không tìm thấy field: " + id);
		}

		@Test(dependsOnMethods = "submitIdentity")
		public void submitReview() {
			apiHelper.fillFromExcel("isInformationConfirmed");
			apiHelper.fillFromExcel("isAgreeTNC");
			
			
		    // Field riêng theo từng luồng
		    if (isGoodlife) {
		    	apiHelper.fillFromExcel("agentCode");
		    	apiHelper.fillFromExcel("agentSupervisorCode");
		    } else if(isSingleHealth || isInpatient || isHospitalCash) {
		    	apiHelper.fillFromExcel("isAgreeWithProductConsent");
		    	apiHelper.fillFromExcel("isHospitalList");
		    } else if(isMedicashCare || isPersonalAccident) {
		    	apiHelper.fillFromExcel("isAgreeWithProductConsent");
			}
		    
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("processId", processId);
			body.put("fields", ApiHelper.reviewFields);
			
			Response res = apiHelper.authSpec("SHE_Review")
					.contentType("application/json; charset=UTF-8")
					.body(body)
				.when()
					.post(baseUrl + "/journey/submit-field")
				.then()
					.log().ifValidationFails()
//					.log().all() //nếu lỗi mở lên để xem log lỗi
					.statusCode(200)
					.extract().response();
			ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
			Assert.assertNotNull(ApiHelper.reviewFields, "Không có data.fields, response: " + res.asString());	

		}
		

						
		@Test(dependsOnMethods = "submitReview")
		public void submitPayment() {
			apiHelper.fillFromExcel("paymentMethod");
			
			Map<String, Object> body = new LinkedHashMap<>();
			body.put("processId", processId);
			body.put("fields", ApiHelper.reviewFields);
			
			apiHelper.authSpec("PAYMENT_WAITING")
					.contentType("application/json; charset=UTF-8")
					.body(body)
				.when()
					.post(baseUrl + "/journey/submit-field")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract().response();
			
			System.out.println(body);
		}
		
		@Test(dependsOnMethods = "submitPayment", enabled = false)
		public void billGeneration() {
			Map<String, Object> body = new HashMap<>();
			body.put("proposalNo", processId);                 // proposalNo trùng processId (IZIPL...)
			body.put("paymentType", paymentType);
			body.put("deviceType", deviceType);

			Response res = apiHelper.authSpec("BillGeneration")
					.body(body)
				.when()
					.post(baseUrl + "/payment/bill-generation")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.body("id", notNullValue())
					.body("data.billId", notNullValue())
					.body("data.paymentSucceeded", equalTo(false)) // vừa tạo bill nên chưa thanh toán
					.extract().response();

			billId = res.jsonPath().getString("data.billId");
			paymentAmount = res.jsonPath().getString("data.paymentAmount");
			System.out.println("journeyId     = " + journeyId);
			System.out.println("processId     = " + processId);
			System.out.println("billId        = " + billId);
			System.out.println("paymentAmount = " + paymentAmount);
		}
		
		@Test(dependsOnMethods = "billGeneration", enabled = false)
		public void paymentBill() {			
			paymentPolicy.LoginGetToken();			
			JsonPath bill = paymentPolicy.getBill(billId);
			Response confirm = paymentPolicy.payment(billId, bill);
			
			System.out.println("Thanh toán billId = " + billId);
			System.out.println("Status: " + confirm.statusCode());
			System.out.println("Body: " + confirm.asString());
		}
}
