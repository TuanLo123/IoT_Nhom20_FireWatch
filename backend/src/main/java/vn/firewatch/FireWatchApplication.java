package vn.firewatch;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FireWatchApplication {
    public static void main(String[] args) { SpringApplication.run(FireWatchApplication.class, args); }
}
