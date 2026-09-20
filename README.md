#  Event-Driven KYC (Know Your Customer) System

An enterprise-grade, asynchronous microservices architecture designed to handle KYC identity document uploads and perform AI-based Optical Character Recognition (OCR) without blocking the main application threads. 

Built with **Java 21**, **Spring Boot 3**, and **Python**, this system leverages **RabbitMQ** for event-driven messaging and implements the **Circuit Breaker** pattern via **Resilience4j** to ensure maximum fault tolerance and system reliability.

##  Architecture Overview

Unlike traditional synchronous REST APIs where the user waits for heavy AI processing to finish, this system is completely decoupled:

1. **Producer (Spring Boot):** Secures endpoints with JWT, accepts multipart file uploads, persists initial metadata to PostgreSQL (`PENDING` status), and publishes an event to RabbitMQ. It responds to the client in milliseconds.
2. **Message Broker (RabbitMQ):** Acts as the asynchronous bridge, queuing document processing tasks reliably.
3. **Consumer / AI Worker (Python):** Listens to the queue, fetches the uploaded image, and extracts text/data using **EasyOCR** at its own hardware speed.
4. **Fault Tolerance (Resilience4j):** If the message broker goes down or the network fails, the Circuit Breaker opens and gracefully delegates to a fallback method, saving the system from cascading failures and HTTP 500 errors.

## 🛠 Tech Stack & Technologies

*   **Core Backend:** Java 21, Spring Boot 3, Spring Data JPA
*   **AI Worker:** Python 3, EasyOCR, Pika (AMQP Client)
*   **Message Broker:** RabbitMQ (CloudAMQP)
*   **Database:** PostgreSQL / Hibernate
*   **Security:** Spring Security, JWT (JSON Web Tokens)
*   **Resilience & Reliability:** Resilience4j (Circuit Breaker)
*   **Build Tool:** Maven

##  Key Features

*   **Asynchronous Event-Driven Processing:** Zero blocking on the main server thread during heavy AI/OCR computations.
*   **Stateless JWT Authentication:** Highly secure, scalable authentication mechanism for all API endpoints.
*   **Circuit Breaker Fallback:** Graceful degradation when external services (RabbitMQ) are unavailable.
*   **Secure Environment Configuration:** All sensitive credentials (DB passwords, JWT secrets, AMQP URLs) are strictly isolated using environment properties.

##  Getting Started

### Prerequisites
*   Java 21 & Maven
*   Python 3.10+
*   PostgreSQL running locally or in the cloud
*   RabbitMQ instance (Local or CloudAMQP)

### 1. Clone the Repository
```bash
git clone https://github.com/BBerkayErciyes/kyc-system-workspace.git
cd kyc-system-workspace
```

### 2. Environment Setup (Security First)
This project uses environment variables for security. You must create the configuration files locally (they are ignored by Git).

**For Java Backend:** Create an `env.properties` file in the `core-backend` root:
```properties
JWT_SECRET=your_super_secret_jwt_signature_key_here
DB_PASSWORD=your_postgresql_password
RABBITMQ_URL=amqps://user:password@host/vhost
```

**For Python Worker:** Create a `.env` file in the `ai-service` root:
```env
RABBITMQ_URL=amqps://user:password@host/vhost
```

### 3. Run the Java Backend (Producer)
```bash
cd core-backend
./mvnw clean spring-boot:run
```

### 4. Run the Python AI Worker (Consumer)
```bash
cd ai-service
pip install -r requirements.txt
python app.py
```

## 🔌 API Endpoints (Postman / cURL)

### 1. Authentication
*   `POST /api/v1/auth/register` - Register a new user (Body: `email`, `password`)
*   `POST /api/v1/auth/login` - Authenticate and receive a JWT Token

### 2. KYC Document Operations (Requires Bearer Token)
*   `POST /kyc/upload` - Upload an ID document.
    *   *Headers:* `Authorization: Bearer <your_jwt_token>`
    *   *Body:* `multipart/form-data` (Key: `file`, Type: File)
*   `GET /kyc/documents` - Retrieve all uploaded documents and their current AI processing status (`PENDING`, `APPROVED`, `REJECTED`).

##  Fault Tolerance Demonstration
To test the Circuit Breaker:
1. Shut down your internet connection or provide an invalid RabbitMQ URL in `env.properties`.
2. Attempt to upload a document via the `/kyc/upload` endpoint.
3. Observe that the API does not crash. It intercepts the failure, logs a warning, activates the Fallback Plan, and returns a `200 OK` response with a `REJECTED` status due to system unavailability.

---
*Developed as a showcase of modern, scalable backend engineering practices.*