package IZIon24API;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.lessThan;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.hamcrest.Matchers.hasItems;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.testng.Assert;
import org.testng.annotations.Test;

import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import testApi.ApiHelper;
import testApi.baseTest;

public class RenewSHE extends baseTest {
	ApiHelper apiHelper = new ApiHelper();
	PaymentPolicy paymentPolicy = new PaymentPolicy();
	
	// ======================= BIẾN DÙNG CHUNG GIỮA CÁC STEP =======================
	private static String EBTaccessToken; // set ở login_shouldReturnAccessToken
	private String journeyId;             // set ở journeyStart
	private String renewProcessId;
	private String policyNo;
	private String processId;             // set ở journeyStart (= proposalNo, dạng IZIPL...)
	private String billId;                // MỤC TIÊU: set ở billGeneration
	private String paymentAmount;         // set ở billGeneration	
	// ======================= TEST FLOW =======================
	
	private List<Map<String, Object>> renewFields;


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
		body.put("productId", "");
		body.put("ProductSubCategory", "1");
		body.put("Gender", gender);
		body.put("DOB", dateOfBirth);
		body.put("ProductCategory", "1");

		Response res = given()
				.contentType(ContentType.JSON)
				.accept(ACCEPT)
				.header("Authorization", "Bearer " + EBTaccessToken) // token ngắn của eBao, khác JWT Cognito
				.header("User-Agent", uaPrefix + "SearchExtendedScreen")
				.body(body)
				.log().ifValidationFails()
			.when()
				.post(baseUrl + "/api/v1/master/ebao/load-product-by-rule")
			.then()
				.log().ifValidationFails()
				.statusCode(200)
				.extract().response();

		Assert.assertFalse(res.asString().isBlank(), "Response rỗng");
	}

	@Test(dependsOnMethods = "loadProductByRule")
	public void getPlanDetail() {
		Response res = apiHelper.spec("SearchExtendedScreen")
			.when()
				.get(baseUrl + "/master/products/plan/" + productId + "/" + planId)
			.then()
				.log().ifValidationFails()
				.statusCode(200)
				.body("id", notNullValue())
				.body("data.insurerKey", equalTo(carrierId))
				.body("data.categoryCode", equalTo("1"))
				.body("data.subCategoryCode", equalTo("1"))
				.body("data.productCode", equalTo(productCode))
				.body("data.productId", equalTo(productId))
				.body("data.planId", equalTo(planId))
				.body("data.tenor", notNullValue())
				.extract().response();

		// Cập nhật biến dùng chung từ response thực tế
		planId = res.jsonPath().getString("data.planId");
		productId = res.jsonPath().getString("data.productId");
		insurerKey = res.jsonPath().getString("data.insurerKey");
//		sumInsured = ApiHelper.money(res.jsonPath().getString("data.sumInsured"));
//		premium = ApiHelper.money(res.jsonPath().getString("data.premium"));
	}

	@Test(dependsOnMethods = {"loginUser","getPlanDetail"})
	public void journeyStart() {
		Map<String, Object> body = new HashMap<>();
		body.put("carrierId", insurerKey);
		body.put("planId", planId);
		body.put("productId", productId);
		body.put("carrierProductSubCategory", "1");
		body.put("carrierProductCategory", "1");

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
	public void submitRegistration() {
//		String processId = "UAT04250791";
	    boolean found = false;
	    for (Map<String, Object> field : ApiHelper.reviewFields) {
	        if ("policyHolderRelation".equals(field.get("id"))) {
	            field.put("value", "1"); // String, trùng với options[].id
	            found = true;
	            break;
	        }
	    }
	    Assert.assertTrue(found, "Không tìm thấy field policyHolderRelation");
		
		
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("processId", processId);
		body.put("fields", ApiHelper.reviewFields);

		System.out.println(body);

		Response res = apiHelper.authSpec("ReviewInformation")
				.contentType("application/json; charset=UTF-8")
				.body(body)
			.when()
				.post(baseUrl + "/journey/submit-field")
			.then()
				.log().ifValidationFails()
//				.log().all()
				.statusCode(200)
				.extract().response();
		
		// fields của màn tiếp theo (SHE_IdentityVerification)
		ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
				Assert.assertNotNull(ApiHelper.reviewFields, "Không có data.fields, response: " + res.asString());
	}
	
	@Test(dependsOnMethods = "submitRegistration")
	public void submitIdentity() {
		apiHelper.fillIfEmpty("policyHolderNationalId",     () -> nationalId);
		apiHelper.fillIfEmpty("policyHolderNidDateOfIssue", () -> ApiHelper.apiDate(nidDateOfIssue));
		apiHelper.fillIfEmpty("policyHolderFullName",       () -> fullName);
		apiHelper.fillIfEmpty("policyHolderDateOfBirth",    () -> ApiHelper.apiDate(dateOfBirth));
		apiHelper.fillIfEmpty("policyHolderGender",         () -> ApiHelper.genderCode(gender));
		apiHelper.fillIfEmpty("policyHolderProvince",       () -> req("provinceCode")); // vd: 01
		apiHelper.fillIfEmpty("policyHolderWard",           () -> req("wardCode"));     // vd: 00004
		apiHelper.fillIfEmpty("policyHolderAddress",        () -> address);
		apiHelper.fillIfEmpty("policyHolderMobileNumber",   () -> req("policyHolderMobileNumber"));

		
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("processId", processId);
		body.put("fields", ApiHelper.reviewFields);

		System.out.println(body);

		Response res = apiHelper.authSpec("ReviewInformation")
				.contentType("application/json; charset=UTF-8")
				.body(body)
			.when()
				.post(baseUrl + "/journey/submit-field")
			.then()
				.log().ifValidationFails()
				.statusCode(200)
				.extract().response();
		
		// Cập nhật reviewFields sang màn hình SHE_Questionnaire
		ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
	}
		
	@Test(dependsOnMethods = "submitIdentity")
	public void submitQuestionnaire() {
		apiHelper.fillFromExcel("questionnaire1");
		apiHelper.fillFromExcel("questionnaire2");
		apiHelper.fillFromExcel("questionnaire3");
		
		
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("processId", processId);
		body.put("fields", ApiHelper.reviewFields);
		
		Response res = apiHelper.authSpec("SHE_Questionnaire")
				.contentType("application/json; charset=UTF-8")
				.body(body)
			.when()
				.post(baseUrl + "/journey/submit-field")
			.then()
				.log().ifValidationFails()
				.statusCode(200)
				.extract().response();
		
		// Cập nhật reviewFields sang màn hình SHE_Questionnaire
		ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
		ApiHelper.reviewFields.forEach(f -> System.out.println(
						f.get("id") + " | value=" + f.get("value")
						+ " | required=" + f.get("required")
						+ " | options=" + f.get("options")));
	}
		
	@Test(dependsOnMethods = "submitQuestionnaire")
	public void submitReview() {
		apiHelper.fillFromExcel("isInformationConfirmed");
		apiHelper.fillFromExcel("isAgreeTNC");
		    
	    boolean isHealthGroup = isSingleHealth || isInpatient || isHospitalCash;

	    // SingleHealth, Inpatient, HospitalCash, MedicashCare
	    if (isHealthGroup || isMedicashCare) {
	        apiHelper.fillFromExcel("isAgreeWithProductConsent");
	    }

	    // SingleHealth, Inpatient, HospitalCash
	    if (isHealthGroup) {
	        apiHelper.fillFromExcel("isHospitalList");
	    }

	    // Goodlife, Inpatient, HospitalCash (không có SingleHealth)
	    if (isGoodlife || isInpatient || isHospitalCash) {
	        apiHelper.fillFromExcel("agentCode");
	        apiHelper.fillFromExcel("agentSupervisorCode");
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
//				.log().all() //nếu lỗi mở lên để xem log lỗi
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
	
	@Test(dependsOnMethods = "submitPayment")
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
	
	
	@Test(dependsOnMethods = "billGeneration", enabled = true)
	public void paymentBill() {
		paymentPolicy.LoginGetToken();
		JsonPath bill = paymentPolicy.getBill(billId);
		Response confirm = paymentPolicy.payment(billId, bill);	
		System.out.println("Thanh toán billId = " + billId);
		System.out.println("Status: " + confirm.statusCode());
		System.out.println("Body: " + confirm.asString());
	}
	
	///////////////////////////////// RENEW///////////////////////////////////
	@Test(dependsOnMethods = "paymentBill")
	public void RenewAbility() throws InterruptedException {
		// 1. Tìm policyNumber theo proposalNumber (= processId)
		// Thử tối đa 10 lần vì hợp đồng có thể được cấp trễ sau thanh toán
		for (int i = 0; i < 10 && policyNo == null; i++) {
			if (i > 0) Thread.sleep(2000);

			policyNo = apiHelper.authSpec("BillGeneration")
				.when()
					.get(baseUrl + "/user/policies")
				.then()
					.log().ifValidationFails()
					.statusCode(200)
					.extract()
					.path("data.all.find { it.proposalNumber == '" + processId + "' }.policyNumber");
		}
		org.testng.Assert.assertNotNull(policyNo, "Không tìm thấy policyNumber của " + processId);
		System.out.println("policyNo = " + policyNo);

		// 2. Kiểm tra điều kiện tái tục
		apiHelper.authSpec("BillGeneration")
			.when()
				.get(baseUrl + "/renew/renewability-check/" + policyNo)
			.then()
				.log().ifValidationFails()
				.statusCode(200)
				.body("id", notNullValue())
				.body("data.status", equalTo("INSURED_ENABLE"))
				.body("data.isDiscount", notNullValue())
				.body("data.processId", nullValue())
				.body("data.oldPremium", nullValue())
				.body("data.renewalPremium", nullValue())
				.body("data.replaceInfo", nullValue());
	}
	
	@Test(dependsOnMethods = "RenewAbility")
	public void RenewStart() {
		Map<String, Object> body = new HashMap<>();
		body.put("carrierId", req("carrierId"));
		body.put("planId", req("planID"));
		body.put("productId", req("productid"));
		body.put("policyNumber", policyNo);

		Response res = apiHelper.authSpec("BillGeneration")
				.contentType("application/json; charset=UTF-8")
				.body(body)
			.when()
				.post(baseUrl + "/renew/start")
			.then()
				.log().ifValidationFails()
				.statusCode(200)
				.body("data.currentStage", equalTo("RENEWAL_SHE_Questionnaire"))
				.body("data.refPolicyNumber", equalTo(policyNo))
				.extract().response();

		renewProcessId = res.jsonPath().getString("data.processId");
		ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
	}
	
	
	@Test(dependsOnMethods = "RenewStart")
	public void RenewSubmitQuestionnaire() {
		apiHelper.fillFromExcel("questionnaire1");
		apiHelper.fillFromExcel("questionnaire2");
		apiHelper.fillFromExcel("questionnaire3");
		apiHelper.fillFromExcel("questionnaire4");
		
		
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("processId", renewProcessId);
		body.put("fields", ApiHelper.reviewFields);
		
		Response res = apiHelper.authSpec("SHE_Questionnaire")
				.contentType("application/json; charset=UTF-8")
				.body(body)
			.when()
				.post(baseUrl + "/journey/submit-field")
			.then()
				.log().ifValidationFails()
				.statusCode(200)
				.extract().response();
		
		// Cập nhật reviewFields sang màn hình SHE_Questionnaire
		ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
		ApiHelper.reviewFields.forEach(f -> System.out.println(
						f.get("id") + " | value=" + f.get("value")
						+ " | required=" + f.get("required")
						+ " | options=" + f.get("options")));
	}
	
	
	@Test(dependsOnMethods = "RenewSubmitQuestionnaire")
	public void RenewSubmitReview() {
		apiHelper.fillFromExcel("isInformationConfirmed");
		apiHelper.fillFromExcel("isAgreeTNC");
		    
	    boolean isHealthGroup = isSingleHealth || isInpatient || isHospitalCash;

	    // SingleHealth, Inpatient, HospitalCash, MedicashCare
	    if (isHealthGroup || isMedicashCare) {
	        apiHelper.fillFromExcel("isAgreeWithProductConsent");
	    }

	    // SingleHealth, Inpatient, HospitalCash
	    if (isHealthGroup) {
	        apiHelper.fillFromExcel("isHospitalList");
	    }

	    // Goodlife, Inpatient, HospitalCash (không có SingleHealth)
	    if (isGoodlife || isInpatient || isHospitalCash) {
	        apiHelper.fillFromExcel("agentCode");
	        apiHelper.fillFromExcel("agentSupervisorCode");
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
//				.log().all() //nếu lỗi mở lên để xem log lỗi
				.statusCode(200)
				.extract().response();
		ApiHelper.reviewFields = res.jsonPath().getList("data.fields");
		Assert.assertNotNull(ApiHelper.reviewFields, "Không có data.fields, response: " + res.asString());		
	}
	
	@Test(dependsOnMethods = "RenewSubmitReview")
	public void RenewSubmitPayment() {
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
	
	@Test(dependsOnMethods = "RenewSubmitPayment")
	public void RenewBillGeneration() {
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
	
	
	@Test(dependsOnMethods = "RenewBillGeneration", enabled = false)
	public void RenewPaymentBill() {
		paymentPolicy.LoginGetToken();
		JsonPath bill = paymentPolicy.getBill(billId);
		Response confirm = paymentPolicy.payment(billId, bill);	
		System.out.println("Thanh toán billId = " + billId);
		System.out.println("Status: " + confirm.statusCode());
		System.out.println("Body: " + confirm.asString());
	}
}
