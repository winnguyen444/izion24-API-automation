package testApi;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.testng.Assert;
import org.testng.annotations.BeforeClass;

import io.restassured.RestAssured;


/**
 * Class dùng chung: đọc dữ liệu test từ Excel + cấu hình môi trường.
 * Class test nào cần chỉ việc: public class XXX extends BaseTest { ... }
 * TestNG tự chạy setup() (@BeforeClass) trước các @Test của class con.
 *
 * Chạy: mvn test -Denv=UAT -Dsheet=MedicashCare -DexcelRow=0
 */
public abstract class baseTest {

	// ======================= CẤU HÌNH MÔI TRƯỜNG =======================
	private static final Map<String, String> ENVS = Map.of(
			"SIT", "https://api.dev2.izion24.com.vn",
			"PREPROD", "https://api.preprod.izion24.com.vn",
			"UAT", "https://api.uat2.izion24.com.vn");

	protected static final String WEBSITE_URL = "https://sandbox-sg.insuremo.com";
	protected static final String ACCEPT = "application/json, text/plain, */*";

	protected static String cfg(String key, String def) {
		return System.getProperty(key, def);
	}

	protected final String env = cfg("env", "UAT").toUpperCase();
	protected final String baseUrl = Objects.requireNonNull(ENVS.get(env), "env không hợp lệ: " + env);

	// ======================= DỮ LIỆU TỪ EXCEL =======================
	public static Map<String, String> data; // dòng Excel đang dùng

	protected static String secretKey;
	protected String appCheckToken;
	protected String deviceToken;
	protected String deviceId;
	protected static String uaPrefix;
	protected String ebaoUser;
	protected String ebaoPass;
	protected String paymentType;
	protected String deviceType;

	protected String phone;
	protected String mpin;

	protected String carrierId;
	protected String productCode;
	protected String productId;
	protected String planId;
	protected String insurerKey;

	protected String fullName;
	protected String dateOfBirth;
	protected String gender;
	protected String nationalId;
	protected String nidDateOfIssue;
	protected String address;
	protected String policyHolderMobileNumber;

	// cờ theo sản phẩm (sheet)
	protected boolean isGoodlife;
	protected boolean isSingleHealth;
	protected boolean isInpatient;
	protected boolean isMedicashCare;
	protected boolean isHospitalCash;	
	protected boolean isFamaliHealth;
	protected boolean isMotobike;
	protected boolean isHousehold;
	protected boolean isPersonalAccident;
	protected boolean isBreastCancerInsurance;
	protected boolean isTravel;
	protected boolean isFamaliAccident;
	protected boolean isMotorcyclePhysical;
	
	

	// ======================= ĐỌC EXCEL (Apache POI) =======================
	private static final DataFormatter FORMATTER = new DataFormatter();
	private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd");

	/**
	 * Mở file Excel, thử lần lượt: đường dẫn file thật -> classpath -> tìm ngược lên
	 * thư mục gốc project rồi vào src/test/resources.
	 */
	private static InputStream openExcel(String path) throws IOException {
		StringBuilder tried = new StringBuilder();
		String rel = path.replace('\\', '/').replaceFirst("^/", "").replaceFirst("^src/test/resources/", "");

		// 1) đường dẫn file thật
		File f = new File(path);
		tried.append("\n  - file: ").append(f.getAbsolutePath());
		if (f.isFile()) return new FileInputStream(f);

		// 2) classpath
		InputStream in = baseTest.class.getClassLoader().getResourceAsStream(rel);
		tried.append("\n  - classpath: ").append(rel);
		if (in != null) return in;

		// 3) từ vị trí class lên thư mục gốc project
		try {
			File dir = new File(baseTest.class.getProtectionDomain().getCodeSource().getLocation().toURI());
			for (int i = 0; i < 5 && dir != null; i++, dir = dir.getParentFile()) {
				File cand = new File(dir, "src/test/resources/" + rel);
				tried.append("\n  - ").append(cand.getAbsolutePath());
				if (cand.isFile()) return new FileInputStream(cand);
			}
		} catch (Exception ignore) {
			// bỏ qua, báo lỗi bên dưới
		}
		throw new FileNotFoundException("Không tìm thấy file Excel '" + path + "'. Đã thử:" + tried);
	}

	/** Dòng 1 = tên cột; mỗi dòng sau = 1 bộ dữ liệu. sheetName = null -> sheet đầu tiên. */
	protected static List<Map<String, String>> readExcel(String filePath, String sheetName) throws IOException {
		List<Map<String, String>> rows = new ArrayList<>();
		try (InputStream in = openExcel(filePath);
				Workbook wb = WorkbookFactory.create(in)) {
			Sheet sheet = (sheetName == null) ? wb.getSheetAt(0) : wb.getSheet(sheetName);
			if (sheet == null) {
				throw new IllegalArgumentException("Không có sheet: " + sheetName);
			}
			Row header = sheet.getRow(sheet.getFirstRowNum());
			List<String> keys = new ArrayList<>();
			for (Cell c : header) {
				keys.add(FORMATTER.formatCellValue(c).trim());
			}
			for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
				Row row = sheet.getRow(r);
				if (row == null) continue;
				Map<String, String> map = new LinkedHashMap<>();
				boolean empty = true;
				for (int c = 0; c < keys.size(); c++) {
					String v = cellToString(row.getCell(c));
					if (!v.isEmpty()) empty = false;
					map.put(keys.get(c), v);
				}
				if (!empty) rows.add(map);
			}
		}
		return rows;
	}

	private static String cellToString(Cell cell) {
		if (cell == null) return "";
		if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
			return cell.getLocalDateTimeCellValue().toLocalDate().format(ISO);
		}
		return FORMATTER.formatCellValue(cell).trim();
	}

	/** Chuẩn hoá ngày về yyyy-MM-dd. Nhận serial Excel ("35334"), "yyyy-MM-dd" hoặc "dd/MM/yyyy". */
	protected static String toIsoDate(String v) {
		v = v.trim();
		if (v.matches("\\d{4,6}(\\.0+)?")) {
			return DateUtil.getLocalDateTime(Double.parseDouble(v)).toLocalDate().format(ISO);
		}
		if (v.matches("\\d{1,2}/\\d{1,2}/\\d{4}")) {
			return LocalDate.parse(v, DateTimeFormatter.ofPattern("d/M/yyyy")).format(ISO);
		}
		return v.length() >= 10 ? v.substring(0, 10) : v;
	}

	/**
	 * Lấy giá trị BẮT BUỘC: ưu tiên -Dcột (nếu có), sau đó tới ô Excel.
	 * Thử lần lượt từng tên cột truyền vào.
	 */
	protected String req(String... columns) {
		for (String col : columns) {
			String v = System.getProperty(col);
			if (v == null || v.isBlank()) v = data.get(col);
			if (v != null && !v.isBlank()) {
				if (v.startsWith("<<")) {
					throw new IllegalStateException("Cột '" + col + "' trong Excel vẫn là placeholder: " + v
							+ " -> hãy điền giá trị thật (hoặc truyền -D" + col + "=...)");
				}
				return v;
			}
		}
		throw new IllegalStateException("Excel thiếu giá trị cho cột: " + String.join(" / ", columns)
				+ ". Các cột có trong file: " + data.keySet());
	}

	// ======================= SETUP: ĐỌC EXCEL =======================
	@BeforeClass
	public void setup() throws IOException {
		// SHE = Goodlife / SingleHealth / Inpatient / MedicashCare / HospitalCash
		// FHE = FamaliHealth
		// FEMOTOR = Motobike
		// HHE = HouseholdE
		RestAssured.baseURI = WEBSITE_URL;
		String excelPath = cfg("excel", "dataExcel/info.xlsx");
		String sheet = cfg("sheet", "SingleHealth").trim(); 		
		
		// SHE
		isGoodlife = "Goodlife".equalsIgnoreCase(sheet);
		isSingleHealth = "SingleHealth".equalsIgnoreCase(sheet);
		isInpatient = "Inpatient".equalsIgnoreCase(sheet);
		isMedicashCare = "MedicashCare".equalsIgnoreCase(sheet);
		isHospitalCash = "HospitalCash".equalsIgnoreCase(sheet);
		
		//FAC_2026
		isFamaliAccident = "FamaliAccident".equalsIgnoreCase(sheet);
		
		//FHE
		isFamaliHealth = "FamaliHealth".equalsIgnoreCase(sheet);
		
		//FEMOTOR
		isMotobike = "Motobike".equalsIgnoreCase(sheet);
		isMotorcyclePhysical = "MotorcyclePhysical".equalsIgnoreCase(sheet);
		
		//HHE
		isHousehold = "HouseholdE".equalsIgnoreCase(sheet);
		
		//PAC
		isPersonalAccident = "PersonalAccident".equalsIgnoreCase(sheet);
		
		//BRC
		isBreastCancerInsurance = "BreastCancerInsurance".equalsIgnoreCase(sheet);
		
		//FETRAVEL
		isTravel = "Travel".equalsIgnoreCase(sheet);
	
		int rowIndex = Integer.parseInt(cfg("excelRow", "2")); // chọn dòng dữ liệu trong Excel

		List<Map<String, String>> rows = readExcel(excelPath, sheet);

		Assert.assertFalse(rows.isEmpty(), "File Excel không có dòng dữ liệu: " + excelPath);
		Assert.assertTrue(rowIndex < rows.size(),
				"excelRow=" + rowIndex + " vượt quá số dòng dữ liệu (" + rows.size() + ")");
		data = rows.get(rowIndex);

		// --- Người được bảo hiểm ---
		fullName       = req("fullName");
		dateOfBirth    = toIsoDate(req("dateOfBrith", "dateOfBirth")); // file gốc viết "Brith"
		nationalId     = req("nationalId");
		nidDateOfIssue = toIsoDate(req("nidDateOfIssue"));
		phone          = req("phone");
		gender         = req("gender");
		address        = req("address");
		mpin           = req("mpin");

		// --- Sản phẩm ---
		productId      = req("productid", "productId");
		planId         = req("planID", "planId");
		carrierId      = req("carrierId");
		insurerKey     = carrierId;
		productCode    = req("productCode");

		// --- Thiết bị / token / secret / tài khoản eBao ---
		secretKey      = req("secretKey");
		deviceId       = req("deviceId");
		String env     = req("env").trim().toUpperCase();
		appCheckToken  = req("appCheckToken" + env);
		deviceToken    = req("deviceToken");
		ebaoUser       = req("ebaoUser");
		ebaoPass       = req("ebaoPass");
		paymentType    = req("paymentType");
		deviceType     = req("deviceType");

		uaPrefix = "Izion24UAT/ios-0.0.787.787-" + deviceId + "-iPhone14,2-";
		System.out.println("Excel row " + rowIndex + " (" + excelPath + "): fullName=" + fullName
				+ ", phone=" + phone + ", productId=" + productId + ", planId=" + planId);
	}
	

}
