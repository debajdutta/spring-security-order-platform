package io.github.debajdutta.inventoryservice.stock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;

/** Demo stock is created once; later starts keep what's there. */
@SpringBootTest
@ExtendWith(OutputCaptureExtension.class)
class StockSeederTests {

	@Autowired
	StockSeeder seeder;

	@Autowired
	StockRepository stock;

	@Test
	void seedsOnlyMissingProducts(CapturedOutput output) {
		assertThat(seeder.seed()).isZero();   // the application start already created them
		assertThat(stock.count()).isEqualTo(StockSeeder.DEMO_STOCK.size());
		assertThat(output).contains("Stock: 15 products in database (created 0)");
	}

	@Test
	void twoProductsAreSoldOut() {
		assertThat(stock.find("27-inch Monitor")).get().extracting(StockLevel::quantity).isEqualTo(0);
		assertThat(stock.find("standing desk")).get().extracting(StockLevel::quantity).isEqualTo(0);
	}
}
