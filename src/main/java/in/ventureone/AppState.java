package in.ventureone;
import jakarta.persistence.*;
import java.time.LocalDateTime;
@Entity
@Table(name="venture_one_state")
public class AppState {
 @Id @Column(length=80) private String stateKey;
 @Lob @Column(columnDefinition="LONGTEXT",nullable=false) private String payload;
 private LocalDateTime updatedAt;
 public AppState(){}
 public AppState(String key,String payload){this.stateKey=key;this.payload=payload;this.updatedAt=LocalDateTime.now();}
 public String getStateKey(){return stateKey;}
 public String getPayload(){return payload;}
 public void setPayload(String payload){this.payload=payload;this.updatedAt=LocalDateTime.now();}
 public LocalDateTime getUpdatedAt(){return updatedAt;}
}